package com.nobitech.jansignal.admin.application;

import com.nobitech.jansignal.admin.api.dto.CreateVenueRequest;
import com.nobitech.jansignal.admin.api.dto.UpdateVenueRequest;
import com.nobitech.jansignal.admin.api.dto.UpsertOperatorRequest;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.auth.persistence.OperatorMembershipItem;
import com.nobitech.jansignal.auth.persistence.OperatorMembershipRepository;
import com.nobitech.jansignal.common.exception.BusinessConflictException;
import com.nobitech.jansignal.venue.persistence.PublicVenueLookupItem;
import com.nobitech.jansignal.venue.persistence.PublicVenueLookupRepository;
import com.nobitech.jansignal.venue.persistence.TenantItem;
import com.nobitech.jansignal.venue.persistence.TenantRepository;
import com.nobitech.jansignal.venue.persistence.VenueAdministrationTransactionRepository;
import com.nobitech.jansignal.venue.persistence.VenueItem;
import com.nobitech.jansignal.venue.persistence.VenueRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TenantAdministrationServiceTests {

    private TenantRepository tenantRepository;
    private VenueRepository venueRepository;
    private PublicVenueLookupRepository lookupRepository;
    private OperatorMembershipRepository membershipRepository;
    private TenantAdministrationService service;

    private final ActorIdentity admin = new ActorIdentity("https://cognito-idp.ap-south-1.amazonaws.com/pool", "admin-1");
    private final ActorIdentity operatorOnly = new ActorIdentity("https://cognito-idp.ap-south-1.amazonaws.com/pool", "op-1");

    @BeforeEach
    void setUp() {
        tenantRepository = mock(TenantRepository.class);
        venueRepository = mock(VenueRepository.class);
        lookupRepository = mock(PublicVenueLookupRepository.class);
        membershipRepository = mock(OperatorMembershipRepository.class);
        service = new TenantAdministrationService(
                tenantRepository, venueRepository, lookupRepository, membershipRepository);

        OperatorMembershipItem adminMembership = new OperatorMembershipItem();
        adminMembership.setTenantId("ten-demo-01");
        adminMembership.setIssuer(admin.issuer());
        adminMembership.setSubject(admin.subject());
        adminMembership.setRoles(Set.of("TENANT_ADMIN", "OPERATOR"));
        adminMembership.setVenueIds(Set.of("ven-demo-rail-01"));
        adminMembership.setStatus("ACTIVE");
        when(membershipRepository.findMembership("ten-demo-01", admin.issuer(), admin.subject()))
                .thenReturn(Optional.of(adminMembership));

        OperatorMembershipItem opMembership = new OperatorMembershipItem();
        opMembership.setTenantId("ten-demo-01");
        opMembership.setIssuer(operatorOnly.issuer());
        opMembership.setSubject(operatorOnly.subject());
        opMembership.setRoles(Set.of("OPERATOR", "VERIFIER"));
        opMembership.setVenueIds(Set.of("ven-demo-rail-01"));
        opMembership.setStatus("ACTIVE");
        when(membershipRepository.findMembership("ten-demo-01", operatorOnly.issuer(), operatorOnly.subject()))
                .thenReturn(Optional.of(opMembership));

        TenantItem tenant = new TenantItem();
        tenant.setTenantId("ten-demo-01");
        tenant.setName("JanSignal Demo Workspace");
        tenant.setStatus("ACTIVE");
        tenant.setRevision(1L);
        when(tenantRepository.findById("ten-demo-01")).thenReturn(Optional.of(tenant));
    }

    @Test
    void deniesAccessWithoutTenantAdminRole() {
        assertThatThrownBy(() -> service.getTenant(operatorOnly, "ten-demo-01"))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("TENANT_ADMIN");
    }

    @Test
    void createsVenueAndPublicQrLookupForSupportedDomainAndLanguages() {
        when(venueRepository.findById("ten-demo-01", "ven-demo-air-01")).thenReturn(Optional.empty());
        when(lookupRepository.findByQrOrSlug("demo-airport-t1")).thenReturn(Optional.empty());

        VenueItem created = service.createVenue(admin, "ten-demo-01", new CreateVenueRequest(
                "ven-demo-air-01", "Simulated Terminal 1", "AIRPORT",
                "Asia/Kolkata", "en", List.of("en", "hi", "ta"), "demo-airport-t1"));

        assertThat(created.getVenueId()).isEqualTo("ven-demo-air-01");
        assertThat(created.getDomainType()).isEqualTo("AIRPORT");
        assertThat(created.getSupportedLanguages()).containsExactlyInAnyOrder("en", "hi", "ta");
        assertThat(created.getStatus()).isEqualTo("ACTIVE");
        verify(venueRepository).save(any(VenueItem.class));
        verify(lookupRepository).save(any(PublicVenueLookupItem.class));
    }

    @Test
    void rejectsDuplicateQrSlug() {
        when(venueRepository.findById("ten-demo-01", "ven-demo-hosp-01")).thenReturn(Optional.empty());
        when(lookupRepository.findByQrOrSlug("demo-rail-hub")).thenReturn(Optional.of(new PublicVenueLookupItem()));

        assertThatThrownBy(() -> service.createVenue(admin, "ten-demo-01", new CreateVenueRequest(
                "ven-demo-hosp-01", "City Hospital", "HOSPITAL",
                "Asia/Kolkata", "en", List.of("en", "hi"), "demo-rail-hub")))
                .isInstanceOf(BusinessConflictException.class)
                .hasMessageContaining("already in use");
    }

    @Test
    void preventsAdminFromSuspendingThemselves() {
        when(venueRepository.findById("ten-demo-01", "ven-demo-rail-01")).thenReturn(Optional.of(new VenueItem()));

        assertThatThrownBy(() -> service.upsertOperator(admin, "ten-demo-01", new UpsertOperatorRequest(
                admin.issuer(), admin.subject(), Set.of("TENANT_ADMIN"), Set.of("ven-demo-rail-01"), "SUSPENDED")))
                .isInstanceOf(BusinessConflictException.class)
                .hasMessageContaining("cannot suspend yourself");
    }

    @Test
    void usesAtomicTransactionRepositoryForVenueCreateAndUpdateWhenConfigured() {
        VenueAdministrationTransactionRepository txRepo = mock(VenueAdministrationTransactionRepository.class);
        TenantAdministrationService atomicService = new TenantAdministrationService(
                tenantRepository, venueRepository, lookupRepository, membershipRepository, txRepo);

        when(venueRepository.findById("ten-demo-01", "ven-demo-air-02")).thenReturn(Optional.empty());
        when(lookupRepository.findByQrOrSlug("demo-airport-t2")).thenReturn(Optional.empty());

        VenueItem created = atomicService.createVenue(admin, "ten-demo-01", new CreateVenueRequest(
                "ven-demo-air-02", "Simulated Terminal 2", "AIRPORT",
                "Asia/Kolkata", "en", List.of("en", "hi"), "demo-airport-t2"));

        verify(txRepo).createVenueWithLookup(any(VenueItem.class), any(PublicVenueLookupItem.class));
        verify(venueRepository, never()).save(any(VenueItem.class));
        verify(lookupRepository, never()).save(any(PublicVenueLookupItem.class));

        PublicVenueLookupItem lookup = new PublicVenueLookupItem();
        lookup.setQrOrSlug("demo-airport-t2");
        lookup.setStatus("ACTIVE");
        when(venueRepository.findById("ten-demo-01", "ven-demo-air-02")).thenReturn(Optional.of(created));
        when(lookupRepository.findByQrOrSlug("demo-airport-t2")).thenReturn(Optional.of(lookup));

        VenueItem updated = atomicService.updateVenue(admin, "ten-demo-01", "ven-demo-air-02", new UpdateVenueRequest(
                "Terminal 2 Updated", "AIRPORT", "Asia/Kolkata", "en", List.of("en", "hi"), "INACTIVE"));

        assertThat(updated.getStatus()).isEqualTo("INACTIVE");
        assertThat(lookup.getStatus()).isEqualTo("INACTIVE");
        verify(txRepo).updateVenueAndLookup(any(VenueItem.class), eq(1L), eq(lookup));
    }

    @Test
    void rejectsVenueCreationWhenTenantIsSuspendedOrTransactionFails() {
        VenueAdministrationTransactionRepository txRepo = mock(VenueAdministrationTransactionRepository.class);
        TenantAdministrationService atomicService = new TenantAdministrationService(
                tenantRepository, venueRepository, lookupRepository, membershipRepository, txRepo);

        when(venueRepository.findById("ten-demo-01", "ven-demo-air-03")).thenReturn(Optional.empty());
        when(lookupRepository.findByQrOrSlug("demo-airport-t3")).thenReturn(Optional.empty());
        doThrow(new BusinessConflictException("Venue ID or public QR slug already exists: demo-airport-t3"))
                .when(txRepo).createVenueWithLookup(any(VenueItem.class), any(PublicVenueLookupItem.class));

        assertThatThrownBy(() -> atomicService.createVenue(admin, "ten-demo-01", new CreateVenueRequest(
                "ven-demo-air-03", "Terminal 3", "AIRPORT",
                "Asia/Kolkata", "en", List.of("en"), "demo-airport-t3")))
                .isInstanceOf(BusinessConflictException.class)
                .hasMessageContaining("already exists");

        TenantItem suspended = new TenantItem();
        suspended.setTenantId("ten-demo-01");
        suspended.setStatus("SUSPENDED");
        when(tenantRepository.findById("ten-demo-01")).thenReturn(Optional.of(suspended));

        assertThatThrownBy(() -> atomicService.createVenue(admin, "ten-demo-01", new CreateVenueRequest(
                "ven-demo-air-04", "Terminal 4", "AIRPORT",
                "Asia/Kolkata", "en", List.of("en"), "demo-airport-t4")))
                .isInstanceOf(BusinessConflictException.class)
                .hasMessageContaining("not active");
    }
}
