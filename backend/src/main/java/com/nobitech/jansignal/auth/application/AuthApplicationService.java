package com.nobitech.jansignal.auth.application;

import com.nobitech.jansignal.auth.api.dto.AccessibleTenantResponse;
import com.nobitech.jansignal.auth.api.dto.AccessibleVenueResponse;
import com.nobitech.jansignal.auth.api.dto.AuthenticatedOperatorResponse;
import com.nobitech.jansignal.auth.api.dto.EffectivePermissionsResponse;
import com.nobitech.jansignal.auth.api.dto.OperatorMembershipResponse;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.auth.persistence.OperatorMembershipItem;
import com.nobitech.jansignal.auth.persistence.OperatorMembershipRepository;
import com.nobitech.jansignal.common.persistence.PagedResult;
import com.nobitech.jansignal.venue.persistence.TenantItem;
import com.nobitech.jansignal.venue.persistence.TenantRepository;
import com.nobitech.jansignal.venue.persistence.VenueItem;
import com.nobitech.jansignal.venue.persistence.VenueRepository;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Service
@ConditionalOnProperty(prefix = "jansignal.dynamodb", name = "enabled", havingValue = "true")
public class AuthApplicationService {

    private static final int MAX_MEMBERSHIP_PAGES = 4;
    private static final int MEMBERSHIP_PAGE_SIZE = 50;

    private final OperatorMembershipRepository membershipRepository;
    private final TenantRepository tenantRepository;
    private final VenueRepository venueRepository;
    private final VenueAuthorizationService venueAuthorizationService;

    public AuthApplicationService(
            OperatorMembershipRepository membershipRepository,
            TenantRepository tenantRepository,
            VenueRepository venueRepository,
            VenueAuthorizationService venueAuthorizationService) {
        this.membershipRepository = membershipRepository;
        this.tenantRepository = tenantRepository;
        this.venueRepository = venueRepository;
        this.venueAuthorizationService = venueAuthorizationService;
    }

    public AuthenticatedOperatorResponse getAuthenticatedOperator(
            ActorIdentity actor, String displayName, String email) {
        List<OperatorMembershipResponse> activeMemberships = listActiveMemberships(actor);
        return new AuthenticatedOperatorResponse(
                actor.subject(),
                actor.issuer(),
                true,
                !activeMemberships.isEmpty(),
                displayName,
                email);
    }

    public List<OperatorMembershipResponse> listActiveMemberships(ActorIdentity actor) {
        List<OperatorMembershipResponse> results = new ArrayList<>();
        Set<String> seenTenants = new LinkedHashSet<>();
        Map<String, AttributeValue> cursor = null;

        for (int page = 0; page < MAX_MEMBERSHIP_PAGES; page++) {
            PagedResult<OperatorMembershipItem> gsiPage = membershipRepository.listTenantsForUser(
                    actor.issuer(), actor.subject(), MEMBERSHIP_PAGE_SIZE, cursor);

            for (OperatorMembershipItem candidate : gsiPage.items()) {
                String candidateTenantId = candidate.getTenantId();
                if ((candidateTenantId == null || candidateTenantId.isBlank())
                        && candidate.getGsi2Sk() != null
                        && candidate.getGsi2Sk().startsWith("TENANT#")) {
                    candidateTenantId = candidate.getGsi2Sk().substring("TENANT#".length());
                }
                if (candidateTenantId == null || candidateTenantId.isBlank()
                        || !seenTenants.add(candidateTenantId)) {
                    continue;
                }
                Optional<OperatorMembershipItem> authoritativeOpt = membershipRepository.findMembership(
                        candidateTenantId, actor.issuer(), actor.subject());
                if (authoritativeOpt.isEmpty()) {
                    continue;
                }
                OperatorMembershipItem auth = authoritativeOpt.get();
                if (!actor.issuer().equals(auth.getIssuer()) || !actor.subject().equals(auth.getSubject())) {
                    continue;
                }
                if (!"ACTIVE".equalsIgnoreCase(auth.getStatus())) {
                    continue;
                }
                Optional<TenantItem> tenantOpt = tenantRepository.findById(auth.getTenantId());
                if (tenantOpt.isEmpty() || !"ACTIVE".equalsIgnoreCase(tenantOpt.get().getStatus())) {
                    continue;
                }
                Set<String> roles = auth.getRoles() != null
                        ? Collections.unmodifiableSet(auth.getRoles())
                        : Collections.emptySet();
                Set<String> venueIds = auth.getVenueIds() != null
                        ? Collections.unmodifiableSet(auth.getVenueIds())
                        : Collections.emptySet();
                results.add(new OperatorMembershipResponse(
                        auth.getTenantId(),
                        tenantOpt.get().getName(),
                        roles,
                        venueIds,
                        auth.getStatus()));
            }

            cursor = gsiPage.lastEvaluatedKey();
            if (cursor == null || cursor.isEmpty()) {
                break;
            }
        }
        return Collections.unmodifiableList(results);
    }

    public List<AccessibleTenantResponse> listAccessibleTenants(ActorIdentity actor) {
        return listActiveMemberships(actor).stream()
                .map(m -> new AccessibleTenantResponse(
                        m.tenantId(),
                        m.tenantName(),
                        m.roles(),
                        m.venueIds().size()))
                .toList();
    }

    public List<AccessibleVenueResponse> listAccessibleVenues(ActorIdentity actor, String tenantId) {
        OperatorMembershipItem membership = membershipRepository
                .findMembership(tenantId, actor.issuer(), actor.subject())
                .orElseThrow(() -> new AccessDeniedException("Operator does not have membership in tenant"));

        if (!"ACTIVE".equalsIgnoreCase(membership.getStatus())) {
            throw new AccessDeniedException("Operator membership is not active");
        }

        TenantItem tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new AccessDeniedException("Tenant not found"));
        if (!"ACTIVE".equalsIgnoreCase(tenant.getStatus())) {
            throw new AccessDeniedException("Tenant is not active");
        }

        Set<String> assignedVenueIds = membership.getVenueIds();
        if (assignedVenueIds == null || assignedVenueIds.isEmpty()) {
            return List.of();
        }

        Set<String> roles = membership.getRoles() != null
                ? Collections.unmodifiableSet(membership.getRoles())
                : Collections.emptySet();

        List<AccessibleVenueResponse> venues = new ArrayList<>();
        for (String venueId : assignedVenueIds) {
            if (venueId == null || venueId.isBlank()) {
                continue;
            }
            Optional<VenueItem> venueOpt = venueRepository.findById(tenantId, venueId);
            if (venueOpt.isEmpty()) {
                continue;
            }
            VenueItem venue = venueOpt.get();
            if (!tenantId.equalsIgnoreCase(venue.getTenantId()) || !"ACTIVE".equalsIgnoreCase(venue.getStatus())) {
                continue;
            }
            venues.add(new AccessibleVenueResponse(
                    venue.getVenueId(),
                    venue.getTenantId(),
                    venue.getName(),
                    venue.getDomainType(),
                    venue.getQrOrSlug(),
                    venue.getTimezone(),
                    venue.getDefaultLanguage(),
                    roles));
        }
        return Collections.unmodifiableList(venues);
    }

    public EffectivePermissionsResponse getEffectivePermissions(
            ActorIdentity actor, String tenantId, String venueId) {
        AuthorizedContext context = venueAuthorizationService.authorizeVenueAccess(actor, tenantId, venueId);
        Set<String> permissions = OperatorPermissionPolicy.effectivePermissionNames(context.roles());
        return new EffectivePermissionsResponse(
                context.tenantId(),
                context.venueId(),
                context.roles(),
                permissions);
    }
}
