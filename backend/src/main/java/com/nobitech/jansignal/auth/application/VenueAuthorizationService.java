package com.nobitech.jansignal.auth.application;

import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.auth.persistence.OperatorMembershipItem;
import com.nobitech.jansignal.auth.persistence.OperatorMembershipRepository;
import com.nobitech.jansignal.common.exception.BusinessConflictException;
import com.nobitech.jansignal.common.exception.ResourceNotFoundException;
import com.nobitech.jansignal.venue.domain.DomainType;
import com.nobitech.jansignal.venue.persistence.TenantItem;
import com.nobitech.jansignal.venue.persistence.TenantRepository;
import com.nobitech.jansignal.venue.persistence.VenueItem;
import com.nobitech.jansignal.venue.persistence.VenueRepository;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.util.Set;

@Service
@ConditionalOnProperty(prefix = "jansignal.dynamodb", name = "enabled", havingValue = "true")
public class VenueAuthorizationService {

    private final TenantRepository tenantRepository;
    private final VenueRepository venueRepository;
    private final OperatorMembershipRepository membershipRepository;

    public VenueAuthorizationService(
            TenantRepository tenantRepository,
            VenueRepository venueRepository,
            OperatorMembershipRepository membershipRepository) {
        this.tenantRepository = tenantRepository;
        this.venueRepository = venueRepository;
        this.membershipRepository = membershipRepository;
    }

    public AuthorizedContext authorizeVenueAccess(ActorIdentity actor, String tenantId, String venueId) {
        return authorize(actor, tenantId, venueId, null);
    }

    public AuthorizedContext authorize(ActorIdentity actor, String tenantId, String venueId, String requiredRole) {
        if (actor == null) {
            throw new AccessDeniedException("Authenticated actor is required");
        }
        TenantItem tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found"));
        if (!"ACTIVE".equals(tenant.getStatus())) {
            throw new BusinessConflictException("Tenant is not active");
        }

        VenueItem venue = venueRepository.findById(tenantId, venueId)
                .orElseThrow(() -> new ResourceNotFoundException("Venue not found"));
        if (!"ACTIVE".equals(venue.getStatus())) {
            throw new BusinessConflictException("Venue is not active");
        }

        OperatorMembershipItem membership = membershipRepository
                .findMembership(tenantId, actor.issuer(), actor.subject())
                .orElseThrow(() -> new AccessDeniedException("Operator membership not found"));
        if (!"ACTIVE".equals(membership.getStatus())) {
            throw new AccessDeniedException("Operator membership is not active");
        }
        Set<String> roles = membership.getRoles() == null ? Set.of() : membership.getRoles();
        if (roles.isEmpty() || (requiredRole != null && !roles.contains(requiredRole))) {
            throw new AccessDeniedException("Missing required role");
        }
        Set<String> venueIds = membership.getVenueIds();
        if (venueIds == null || !venueIds.contains(venueId)) {
            throw new AccessDeniedException("Operator is not assigned to venue");
        }

        DomainType domainType = DomainType.valueOf(venue.getDomainType());
        long memRev = membership.getMembershipRevision() == null ? 1L : membership.getMembershipRevision();
        return new AuthorizedContext(actor, tenantId, venueId, domainType, null, Set.copyOf(roles), memRev);
    }
}
