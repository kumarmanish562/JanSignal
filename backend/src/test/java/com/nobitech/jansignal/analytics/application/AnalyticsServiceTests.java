package com.nobitech.jansignal.analytics.application;

import com.nobitech.jansignal.analytics.api.dto.VenueAnalyticsResponse;
import com.nobitech.jansignal.announcement.application.PublicFeedSseBroker;
import com.nobitech.jansignal.announcement.persistence.AnnouncementRepository;
import com.nobitech.jansignal.announcement.persistence.AnnouncementVersionItem;
import com.nobitech.jansignal.audit.persistence.AuditEventItem;
import com.nobitech.jansignal.audit.persistence.AuditEventRepository;
import com.nobitech.jansignal.auth.application.VenueAuthorizationService;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.common.persistence.PagedResult;
import com.nobitech.jansignal.observability.OperationalMetricsService;
import com.nobitech.jansignal.publication.persistence.CurrentPublicationItem;
import com.nobitech.jansignal.publication.persistence.CurrentPublicationRepository;
import com.nobitech.jansignal.reconciliation.persistence.ReconciliationRecordItem;
import com.nobitech.jansignal.reconciliation.persistence.ReconciliationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AnalyticsServiceTests {

    @Mock
    private VenueAuthorizationService authorizationService;
    @Mock
    private CurrentPublicationRepository publicationRepository;
    @Mock
    private AnnouncementRepository announcementRepository;
    @Mock
    private ReconciliationRepository reconciliationRepository;
    @Mock
    private AuditEventRepository auditEventRepository;
    @Mock
    private PublicFeedSseBroker sseBroker;
    @Mock
    private OperationalMetricsService metricsService;

    private AnalyticsService analyticsService;
    private final ActorIdentity actor = new ActorIdentity("https://cognito-idp.ap-south-1.amazonaws.com/pool", "op-1");
    private final Instant fixedNow = Instant.parse("2026-12-19T12:00:00Z");

    @BeforeEach
    void setUp() {
        lenient().when(metricsService.snapshot())
                .thenReturn(new OperationalMetricsService.ProcessMetricsSnapshot(4, 1, 0));
        analyticsService = new AnalyticsService(
                authorizationService,
                publicationRepository,
                announcementRepository,
                reconciliationRepository,
                auditEventRepository,
                sseBroker,
                metricsService,
                Clock.fixed(fixedNow, ZoneOffset.UTC));
    }

    @Test
    void rejectsUnauthorizedActorBeforeQueryingRepositories() {
        doThrow(new AccessDeniedException("Forbidden"))
                .when(authorizationService)
                .authorizeVenueAccess(actor, "ten-1", "ven-1");

        assertThrows(AccessDeniedException.class,
                () -> analyticsService.getVenueAnalytics(actor, "ten-1", "ven-1"));

        verifyNoInteractions(publicationRepository, announcementRepository, reconciliationRepository, auditEventRepository);
    }

    @Test
    void aggregatesBoundedMetricsAndTruncationFlags() {
        CurrentPublicationItem pub1 = new CurrentPublicationItem();
        pub1.setAnnouncementId("ann-1");
        pub1.setTitle("Train 12855");
        pub1.setCategory("ARRIVAL");
        pub1.setPriority("HIGH");
        pub1.setPublishedVersionNumber(2);
        pub1.setPublishedAt(fixedNow);

        CurrentPublicationItem pub2 = new CurrentPublicationItem();
        pub2.setAnnouncementId("ann-2");
        pub2.setTitle("Platform Gate");
        pub2.setCategory("ARRIVAL");
        pub2.setPriority("NORMAL");
        pub2.setPublishedVersionNumber(1);
        pub2.setPublishedAt(fixedNow.minusSeconds(60));

        AnnouncementVersionItem pendingVer = new AnnouncementVersionItem();
        pendingVer.setAnnouncementId("ann-3");

        ReconciliationRecordItem recPending = new ReconciliationRecordItem();
        recPending.setStatus("PENDING");
        recPending.setMatchOutcome("CORRECTION_CANDIDATE");

        ReconciliationRecordItem recResolved = new ReconciliationRecordItem();
        recResolved.setStatus("RESOLVED");
        recResolved.setMatchOutcome("DUPLICATE");

        AuditEventItem audit1 = new AuditEventItem();
        audit1.setAction("PUBLISHED");

        when(publicationRepository.listPublicFeed(eq("ten-1"), eq("ven-1"), eq(fixedNow), eq(50), isNull()))
                .thenReturn(new PagedResult<>(List.of(pub1, pub2), Map.of("PK", AttributeValue.fromS("NEXT"))));
        when(announcementRepository.listPendingVerification(eq("ten-1"), eq("ven-1"), eq(50), isNull()))
                .thenReturn(new PagedResult<>(List.of(pendingVer), null));
        when(reconciliationRepository.listConflictQueue(eq("ten-1"), eq("ven-1"), eq(50), isNull()))
                .thenReturn(new PagedResult<>(List.of(recPending, recResolved), null));
        when(auditEventRepository.listByVenue(eq("ten-1"), eq("ven-1"), eq(false), eq(20), isNull()))
                .thenReturn(new PagedResult<>(List.of(audit1), null));
        when(sseBroker.activeConnectionCount("ten-1", "ven-1")).thenReturn(4);

        VenueAnalyticsResponse response = analyticsService.getVenueAnalytics(actor, "ten-1", "ven-1");

        assertEquals("ten-1", response.tenantId());
        assertEquals("ven-1", response.venueId());
        assertEquals(50, response.boundedQueryLimit());
        assertEquals(2, response.activePublicationsCount());
        assertTrue(response.activePublicationsTruncated());
        assertEquals(1, response.pendingVerificationCount());
        assertFalse(response.pendingVerificationTruncated());
        assertEquals(1, response.pendingConflictsCount());
        assertEquals(4, response.liveSseConnections());
        assertEquals(Map.of("ARRIVAL", 2), response.activeByCategory());
        assertEquals(Map.of("HIGH", 1, "NORMAL", 1), response.activeByPriority());
        assertEquals(Map.of("CORRECTION_CANDIDATE", 1), response.conflictsByOutcome());
        assertEquals(Map.of("PUBLISHED", 1), response.recentAuditActions());
        assertEquals(2, response.recentPublications().size());
    }

    @Test
    void handlesEmptyVenueGracefully() {
        when(publicationRepository.listPublicFeed(anyString(), anyString(), any(), anyInt(), isNull()))
                .thenReturn(new PagedResult<>(List.of(), null));
        when(announcementRepository.listPendingVerification(anyString(), anyString(), anyInt(), isNull()))
                .thenReturn(new PagedResult<>(List.of(), null));
        when(reconciliationRepository.listConflictQueue(anyString(), anyString(), anyInt(), isNull()))
                .thenReturn(new PagedResult<>(List.of(), null));
        when(auditEventRepository.listByVenue(anyString(), anyString(), eq(false), anyInt(), isNull()))
                .thenReturn(new PagedResult<>(List.of(), null));
        when(sseBroker.activeConnectionCount(anyString(), anyString())).thenReturn(0);

        VenueAnalyticsResponse response = analyticsService.getVenueAnalytics(actor, "ten-1", "ven-1");

        assertEquals(0, response.activePublicationsCount());
        assertFalse(response.activePublicationsTruncated());
        assertEquals(0, response.pendingVerificationCount());
        assertEquals(0, response.pendingConflictsCount());
        assertTrue(response.activeByCategory().isEmpty());
        assertTrue(response.recentPublications().isEmpty());
    }
}
