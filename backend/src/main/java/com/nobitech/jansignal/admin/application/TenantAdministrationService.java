package com.nobitech.jansignal.admin.application;

import com.nobitech.jansignal.admin.api.dto.CreateVenueRequest;
import com.nobitech.jansignal.admin.api.dto.UpdateTenantRequest;
import com.nobitech.jansignal.admin.api.dto.UpdateVenueRequest;
import com.nobitech.jansignal.admin.api.dto.UpsertOperatorRequest;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.auth.persistence.OperatorMembershipItem;
import com.nobitech.jansignal.auth.persistence.OperatorMembershipRepository;
import com.nobitech.jansignal.common.exception.BusinessConflictException;
import com.nobitech.jansignal.common.exception.ResourceNotFoundException;
import com.nobitech.jansignal.common.persistence.DynamoDbKey;
import com.nobitech.jansignal.common.persistence.DynamoDbKeyFactory;
import com.nobitech.jansignal.translation.domain.LanguageRegistry;
import com.nobitech.jansignal.venue.domain.DomainType;
import com.nobitech.jansignal.venue.persistence.PublicVenueLookupItem;
import com.nobitech.jansignal.venue.persistence.PublicVenueLookupRepository;
import com.nobitech.jansignal.venue.persistence.TenantItem;
import com.nobitech.jansignal.venue.persistence.TenantRepository;
import com.nobitech.jansignal.venue.persistence.VenueAdministrationTransactionRepository;
import com.nobitech.jansignal.venue.persistence.VenueItem;
import com.nobitech.jansignal.venue.persistence.VenueRepository;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

@Service
@ConditionalOnProperty(prefix = "jansignal.dynamodb", name = "enabled", havingValue = "true")
public class TenantAdministrationService {

    private static final String STATUS_ACTIVE = "ACTIVE";
    private static final Set<String> TENANT_STATUSES = Set.of("ACTIVE", "SUSPENDED");
    private static final Set<String> VENUE_STATUSES = Set.of("ACTIVE", "INACTIVE");
    private static final Set<String> OPERATOR_STATUSES = Set.of("ACTIVE", "SUSPENDED");
    private static final Set<String> VALID_ROLES = Set.of("OPERATOR", "VERIFIER", "TENANT_ADMIN");

    private final TenantRepository tenantRepository;
    private final VenueRepository venueRepository;
    private final PublicVenueLookupRepository publicVenueLookupRepository;
    private final OperatorMembershipRepository membershipRepository;
    private final VenueAdministrationTransactionRepository adminTransactionRepository;

    @Autowired
    public TenantAdministrationService(
            TenantRepository tenantRepository,
            VenueRepository venueRepository,
            PublicVenueLookupRepository publicVenueLookupRepository,
            OperatorMembershipRepository membershipRepository,
            ObjectProvider<VenueAdministrationTransactionRepository> adminTransactionRepositoryProvider) {
        this(
                tenantRepository,
                venueRepository,
                publicVenueLookupRepository,
                membershipRepository,
                adminTransactionRepositoryProvider.getIfAvailable());
    }

    public TenantAdministrationService(
            TenantRepository tenantRepository,
            VenueRepository venueRepository,
            PublicVenueLookupRepository publicVenueLookupRepository,
            OperatorMembershipRepository membershipRepository) {
        this(tenantRepository, venueRepository, publicVenueLookupRepository, membershipRepository,
                (VenueAdministrationTransactionRepository) null);
    }

    public TenantAdministrationService(
            TenantRepository tenantRepository,
            VenueRepository venueRepository,
            PublicVenueLookupRepository publicVenueLookupRepository,
            OperatorMembershipRepository membershipRepository,
            VenueAdministrationTransactionRepository adminTransactionRepository) {
        this.tenantRepository = tenantRepository;
        this.venueRepository = venueRepository;
        this.publicVenueLookupRepository = publicVenueLookupRepository;
        this.membershipRepository = membershipRepository;
        this.adminTransactionRepository = adminTransactionRepository;
    }

    public TenantItem getTenant(ActorIdentity actor, String tenantId) {
        requireTenantAdmin(actor, tenantId);
        return tenantRepository.findById(tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found: " + tenantId));
    }

    public TenantItem updateTenant(ActorIdentity actor, String tenantId, UpdateTenantRequest request) {
        requireTenantAdmin(actor, tenantId);
        String status = normalizeEnum(request.status(), TENANT_STATUSES, "tenant status");
        TenantItem item = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found: " + tenantId));
        item.setName(request.name().trim());
        item.setStatus(status);
        item.setRevision(item.getRevision() == null ? 1L : item.getRevision() + 1L);
        item.setUpdatedAt(Instant.now());
        tenantRepository.save(item);
        return item;
    }

    public List<VenueItem> listVenues(ActorIdentity actor, String tenantId) {
        requireTenantAdmin(actor, tenantId);
        return venueRepository.listByTenant(tenantId, 50, null).items();
    }

    public VenueItem createVenue(ActorIdentity actor, String tenantId, CreateVenueRequest request) {
        requireTenantAdmin(actor, tenantId);
        requireActiveTenant(tenantId);

        String venueId = DynamoDbKeyFactory.normalizeLowerId(request.venueId(), "venueId", 36);
        String qrOrSlug = DynamoDbKeyFactory.normalizeLowerId(request.qrOrSlug(), "qrOrSlug", 64);
        DomainType domainType = parseDomainType(request.domainType());
        String defaultLang = LanguageRegistry.requireByCode(request.defaultLanguage()).code();
        List<String> supportedLanguages = normalizeSupportedLanguages(request.supportedLanguages(), defaultLang);

        if (venueRepository.findById(tenantId, venueId).isPresent()) {
            throw new BusinessConflictException("Venue already exists: " + venueId);
        }
        if (publicVenueLookupRepository.findByQrOrSlug(qrOrSlug).isPresent()) {
            throw new BusinessConflictException("Public QR slug is already in use: " + qrOrSlug);
        }

        Instant now = Instant.now();
        DynamoDbKey venueKey = DynamoDbKeyFactory.venueKey(tenantId, venueId);
        VenueItem venue = new VenueItem();
        venue.setPk(venueKey.pk());
        venue.setSk(venueKey.sk());
        venue.setTenantId(tenantId);
        venue.setVenueId(venueId);
        venue.setName(request.name().trim());
        venue.setDomainType(domainType.name());
        venue.setTimezone(request.timezone().trim());
        venue.setDefaultLanguage(defaultLang);
        venue.setSupportedLanguages(supportedLanguages);
        venue.setQrOrSlug(qrOrSlug);
        venue.setStatus(STATUS_ACTIVE);
        venue.setRevision(1L);
        venue.setCreatedAt(now);
        venue.setUpdatedAt(now);

        DynamoDbKey lookupKey = DynamoDbKeyFactory.publicVenueLookupKey(qrOrSlug);
        PublicVenueLookupItem lookup = new PublicVenueLookupItem();
        lookup.setPk(lookupKey.pk());
        lookup.setSk(lookupKey.sk());
        lookup.setQrOrSlug(qrOrSlug);
        lookup.setTenantId(tenantId);
        lookup.setVenueId(venueId);
        lookup.setStatus(STATUS_ACTIVE);
        lookup.setCreatedAt(now);

        if (adminTransactionRepository != null) {
            adminTransactionRepository.createVenueWithLookup(venue, lookup);
        } else {
            venueRepository.save(venue);
            publicVenueLookupRepository.save(lookup);
        }
        return venue;
    }

    public VenueItem updateVenue(ActorIdentity actor, String tenantId, String venueId, UpdateVenueRequest request) {
        requireTenantAdmin(actor, tenantId);
        requireActiveTenant(tenantId);
        VenueItem venue = venueRepository.findById(tenantId, venueId)
                .orElseThrow(() -> new ResourceNotFoundException("Venue not found: " + venueId));

        DomainType domainType = parseDomainType(request.domainType());
        String status = normalizeEnum(request.status(), VENUE_STATUSES, "venue status");
        String defaultLang = LanguageRegistry.requireByCode(request.defaultLanguage()).code();
        List<String> supportedLanguages = normalizeSupportedLanguages(request.supportedLanguages(), defaultLang);

        long expectedRevision = venue.getRevision() == null ? 0L : venue.getRevision();
        venue.setName(request.name().trim());
        venue.setDomainType(domainType.name());
        venue.setTimezone(request.timezone().trim());
        venue.setDefaultLanguage(defaultLang);
        venue.setSupportedLanguages(supportedLanguages);
        venue.setStatus(status);
        venue.setRevision(expectedRevision + 1L);
        venue.setUpdatedAt(Instant.now());

        PublicVenueLookupItem lookupToSave = null;
        if (venue.getQrOrSlug() != null && !venue.getQrOrSlug().isBlank()) {
            lookupToSave = publicVenueLookupRepository.findByQrOrSlug(venue.getQrOrSlug()).orElse(null);
            if (lookupToSave != null) {
                lookupToSave.setStatus(status);
            }
        }

        if (adminTransactionRepository != null) {
            adminTransactionRepository.updateVenueAndLookup(venue, expectedRevision, lookupToSave);
        } else {
            venueRepository.save(venue);
            if (lookupToSave != null) {
                publicVenueLookupRepository.save(lookupToSave);
            }
        }
        return venue;
    }

    public List<OperatorMembershipItem> listOperators(ActorIdentity actor, String tenantId) {
        requireTenantAdmin(actor, tenantId);
        return membershipRepository.listByTenant(tenantId, 50, null).items();
    }

    public OperatorMembershipItem upsertOperator(ActorIdentity actor, String tenantId, UpsertOperatorRequest request) {
        requireTenantAdmin(actor, tenantId);
        requireActiveTenant(tenantId);
        String issuer = DynamoDbKeyFactory.validateIssuer(request.issuer().trim());
        String subject = DynamoDbKeyFactory.validateId(request.subject().trim(), "subject", 128);
        String status = normalizeEnum(request.status(), OPERATOR_STATUSES, "operator status");

        Set<String> normalizedRoles = new LinkedHashSet<>();
        for (String role : request.roles()) {
            String upper = role == null ? "" : role.trim().toUpperCase(Locale.ROOT);
            if (!VALID_ROLES.contains(upper)) {
                throw new IllegalArgumentException("Invalid role: " + role + ". Allowed: " + VALID_ROLES);
            }
            normalizedRoles.add(upper);
        }

        Set<String> normalizedVenues = new LinkedHashSet<>();
        for (String rawVenueId : request.venueIds()) {
            String vid = DynamoDbKeyFactory.normalizeLowerId(rawVenueId, "venueId", 36);
            if (venueRepository.findById(tenantId, vid).isEmpty()) {
                throw new ResourceNotFoundException("Venue not found in tenant " + tenantId + ": " + vid);
            }
            normalizedVenues.add(vid);
        }

        boolean isSelf = issuer.equals(actor.issuer()) && subject.equals(actor.subject());
        if (isSelf && (!STATUS_ACTIVE.equals(status) || !normalizedRoles.contains("TENANT_ADMIN"))) {
            throw new BusinessConflictException("You cannot suspend yourself or remove your own TENANT_ADMIN role.");
        }

        Instant now = Instant.now();
        Optional<OperatorMembershipItem> existing = membershipRepository.findMembership(tenantId, issuer, subject);
        OperatorMembershipItem item = existing.orElseGet(() -> {
            DynamoDbKey key = DynamoDbKeyFactory.operatorMembershipKey(tenantId, issuer, subject);
            OperatorMembershipItem created = new OperatorMembershipItem();
            created.setPk(key.pk());
            created.setSk(key.sk());
            created.setGsi2Pk("USER#" + issuer + "#" + subject);
            created.setGsi2Sk("TENANT#" + DynamoDbKeyFactory.normalizeLowerId(tenantId, "tenantId", 36));
            created.setTenantId(tenantId);
            created.setIssuer(issuer);
            created.setSubject(subject);
            created.setCreatedAt(now);
            created.setMembershipRevision(0L);
            return created;
        });

        item.setRoles(normalizedRoles);
        item.setVenueIds(normalizedVenues);
        item.setStatus(status);
        item.setMembershipRevision(item.getMembershipRevision() == null ? 1L : item.getMembershipRevision() + 1L);
        item.setUpdatedAt(now);
        membershipRepository.save(item);
        return item;
    }

    private void requireActiveTenant(String tenantId) {
        TenantItem tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found: " + tenantId));
        if (!STATUS_ACTIVE.equalsIgnoreCase(tenant.getStatus())) {
            throw new BusinessConflictException("Tenant is not active: " + tenantId);
        }
    }

    private void requireTenantAdmin(ActorIdentity actor, String tenantId) {
        if (actor == null) {
            throw new AccessDeniedException("Authentication is required.");
        }
        OperatorMembershipItem membership = membershipRepository
                .findMembership(tenantId, actor.issuer(), actor.subject())
                .orElseThrow(() -> new AccessDeniedException("No membership found for tenant " + tenantId));
        if (!STATUS_ACTIVE.equalsIgnoreCase(membership.getStatus())) {
            throw new AccessDeniedException("Membership is not active for tenant " + tenantId);
        }
        Set<String> roles = membership.getRoles();
        boolean isAdmin = roles != null && roles.stream().anyMatch(r -> "TENANT_ADMIN".equalsIgnoreCase(r));
        if (!isAdmin) {
            throw new AccessDeniedException("TENANT_ADMIN role is required for administration operations.");
        }
    }

    private static DomainType parseDomainType(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("domainType is required.");
        }
        try {
            return DomainType.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Unsupported domainType: " + raw);
        }
    }

    private static List<String> normalizeSupportedLanguages(List<String> rawLanguages, String defaultLang) {
        Set<String> codes = new LinkedHashSet<>();
        codes.add(defaultLang);
        if (rawLanguages != null) {
            for (String code : rawLanguages) {
                if (code != null && !code.isBlank()) {
                    codes.add(LanguageRegistry.requireByCode(code).code());
                }
            }
        }
        return List.copyOf(codes);
    }

    private static String normalizeEnum(String raw, Set<String> allowed, String label) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException(label + " is required.");
        }
        String upper = raw.trim().toUpperCase(Locale.ROOT);
        if (!allowed.contains(upper)) {
            throw new IllegalArgumentException("Invalid " + label + ": " + raw + ". Allowed: " + allowed);
        }
        return upper;
    }
}
