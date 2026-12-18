package com.nobitech.jansignal.auth.application;

import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.auth.persistence.OperatorMembershipItem;
import com.nobitech.jansignal.auth.persistence.OperatorMembershipRepository;
import org.springframework.security.access.AccessDeniedException;
import com.nobitech.jansignal.venue.persistence.TenantItem;
import com.nobitech.jansignal.venue.persistence.TenantRepository;
import com.nobitech.jansignal.venue.persistence.VenueItem;
import com.nobitech.jansignal.venue.persistence.VenueRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class VenueAuthorizationServiceTests {

    @Mock private TenantRepository tenantRepository;
    @Mock private VenueRepository venueRepository;
    @Mock private OperatorMembershipRepository membershipRepository;

    private final ActorIdentity actor = new ActorIdentity("https://cognito-idp.ap-south-1.amazonaws.com/ap-south-1_SJ8FYdUgu", "sub-1");

    @Test
    void activeMultiRoleMembershipWithAssignedVenueSucceeds() {
        VenueAuthorizationService service = new VenueAuthorizationService(tenantRepository, venueRepository, membershipRepository);
        stubActiveTenantAndVenue("t1", "v1");
        stubMembership("t1", "ACTIVE", Set.of("OPERATOR", "VERIFIER"), Set.of("v1"));

        AuthorizedContext ctx = service.authorize(actor, "t1", "v1", "VERIFIER");
        assertThat(ctx.tenantId()).isEqualTo("t1");
        assertThat(ctx.venueId()).isEqualTo("v1");
        assertThat(ctx.membershipRevision()).isEqualTo(1L);
    }

    @Test
    void suspendedRevokedMissingRoleOrUnassignedVenueAreDenied() {
        VenueAuthorizationService service = new VenueAuthorizationService(tenantRepository, venueRepository, membershipRepository);
        stubActiveTenantAndVenue("t1", "v1");

        // TENANT_ADMIN does not bypass VERIFIER
        stubMembership("t1", "ACTIVE", Set.of("TENANT_ADMIN"), Set.of("v1"));
        assertThatThrownBy(() -> service.authorize(actor, "t1", "v1", "VERIFIER"))
                .isInstanceOf(AccessDeniedException.class);

        // Suspended
        stubMembership("t1", "SUSPENDED", Set.of("OPERATOR"), Set.of("v1"));
        assertThatThrownBy(() -> service.authorize(actor, "t1", "v1", "OPERATOR"))
                .isInstanceOf(AccessDeniedException.class);

        // Revoked
        stubMembership("t1", "REVOKED", Set.of("OPERATOR"), Set.of("v1"));
        assertThatThrownBy(() -> service.authorize(actor, "t1", "v1", "OPERATOR"))
                .isInstanceOf(AccessDeniedException.class);

        // Unassigned venue
        stubMembership("t1", "ACTIVE", Set.of("OPERATOR"), Set.of("v2"));
        assertThatThrownBy(() -> service.authorize(actor, "t1", "v1", "OPERATOR"))
                .isInstanceOf(AccessDeniedException.class);

        // Missing membership
        when(membershipRepository.findMembership("t1", actor.issuer(), actor.subject())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.authorize(actor, "t1", "v1", "OPERATOR"))
                .isInstanceOf(AccessDeniedException.class);
    }

    private void stubActiveTenantAndVenue(String t, String v) {
        TenantItem tenant = new TenantItem();
        tenant.setTenantId(t);
        tenant.setStatus("ACTIVE");
        when(tenantRepository.findById(t)).thenReturn(Optional.of(tenant));

        VenueItem venue = new VenueItem();
        venue.setTenantId(t);
        venue.setVenueId(v);
        venue.setDomainType("RAILWAY");
        venue.setStatus("ACTIVE");
        when(venueRepository.findById(t, v)).thenReturn(Optional.of(venue));
    }

    private void stubMembership(String t, String status, Set<String> roles, Set<String> venueIds) {
        OperatorMembershipItem m = new OperatorMembershipItem();
        m.setTenantId(t);
        m.setStatus(status);
        m.setRoles(roles);
        m.setVenueIds(venueIds);
        m.setMembershipRevision(1L);
        when(membershipRepository.findMembership(t, actor.issuer(), actor.subject())).thenReturn(Optional.of(m));
    }
}
