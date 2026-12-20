package com.nobitech.jansignal.analytics.application;

import com.nobitech.jansignal.analytics.api.dto.VenueAnalyticsResponse;
import com.nobitech.jansignal.announcement.application.PublicFeedSseBroker;
import com.nobitech.jansignal.announcement.persistence.AnnouncementRepository;
import com.nobitech.jansignal.audit.persistence.AuditEventItem;
import com.nobitech.jansignal.audit.persistence.AuditEventRepository;
import com.nobitech.jansignal.auth.application.VenueAuthorizationService;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.observability.OperationalMetricsService;
import com.nobitech.jansignal.publication.persistence.CurrentPublicationItem;
import com.nobitech.jansignal.publication.persistence.CurrentPublicationRepository;
import com.nobitech.jansignal.reconciliation.persistence.ReconciliationRecordItem;
import com.nobitech.jansignal.reconciliation.persistence.ReconciliationRepository;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@ConditionalOnProperty(prefix = "jansignal.dynamodb", name = "enabled", havingValue = "true")
public class AnalyticsService {

    public static final int BOUNDED_QUERY_LIMIT = 50;

    private final VenueAuthorizationService authorizationService;
    private final CurrentPublicationRepository publicationRepository;
    private final AnnouncementRepository announcementRepository;
    private final ReconciliationRepository reconciliationRepository;
    private final AuditEventRepository auditEventRepository;
    private final PublicFeedSseBroker sseBroker;
    private final OperationalMetricsService metricsService;
    private final Clock clock;

    @Autowired
    public AnalyticsService(
            VenueAuthorizationService authorizationService,
            CurrentPublicationRepository publicationRepository,
            AnnouncementRepository announcementRepository,
            ReconciliationRepository reconciliationRepository,
            AuditEventRepository auditEventRepository,
            ObjectProvider<PublicFeedSseBroker> sseBrokerProvider,
            ObjectProvider<OperationalMetricsService> metricsServiceProvider) {
        this(
                authorizationService,
                publicationRepository,
                announcementRepository,
                reconciliationRepository,
                auditEventRepository,
                sseBrokerProvider.getIfAvailable(),
                metricsServiceProvider.getIfAvailable(),
                Clock.systemUTC());
    }

    public AnalyticsService(
            VenueAuthorizationService authorizationService,
            CurrentPublicationRepository publicationRepository,
            AnnouncementRepository announcementRepository,
            ReconciliationRepository reconciliationRepository,
            AuditEventRepository auditEventRepository,
            PublicFeedSseBroker sseBroker,
            OperationalMetricsService metricsService,
            Clock clock) {
        this.authorizationService = authorizationService;
        this.publicationRepository = publicationRepository;
        this.announcementRepository = announcementRepository;
        this.reconciliationRepository = reconciliationRepository;
        this.auditEventRepository = auditEventRepository;
        this.sseBroker = sseBroker;
        this.metricsService = metricsService;
        this.clock = clock;
    }

    public VenueAnalyticsResponse getVenueAnalytics(ActorIdentity actor, String tenantId, String venueId) {
        authorizationService.authorizeVenueAccess(actor, tenantId, venueId);
        Instant now = clock.instant();

        var pubPage = publicationRepository.listPublicFeed(tenantId, venueId, now, BOUNDED_QUERY_LIMIT, null);
        var verPage = announcementRepository.listPendingVerification(tenantId, venueId, BOUNDED_QUERY_LIMIT, null);
        var recPage = reconciliationRepository.listConflictQueue(tenantId, venueId, BOUNDED_QUERY_LIMIT, null);
        var auditPage = auditEventRepository.listByVenue(tenantId, venueId, false, 20, null);

        Map<String, Integer> activeByCategory = new LinkedHashMap<>();
        Map<String, Integer> activeByPriority = new LinkedHashMap<>();
        for (CurrentPublicationItem item : pubPage.items()) {
            String cat = item.getCategory() == null ? "UNKNOWN" : item.getCategory();
            String pri = item.getPriority() == null ? "NORMAL" : item.getPriority();
            activeByCategory.merge(cat, 1, Integer::sum);
            activeByPriority.merge(pri, 1, Integer::sum);
        }

        Map<String, Integer> conflictsByOutcome = new LinkedHashMap<>();
        int pendingConflictsCount = 0;
        for (ReconciliationRecordItem rec : recPage.items()) {
            if (rec.getStatus() == null || "PENDING".equals(rec.getStatus())) {
                pendingConflictsCount++;
                String outcome = rec.getMatchOutcome() == null ? "PENDING_REVIEW" : rec.getMatchOutcome();
                conflictsByOutcome.merge(outcome, 1, Integer::sum);
            }
        }

        Map<String, Integer> recentAuditActions = new LinkedHashMap<>();
        for (AuditEventItem ev : auditPage.items()) {
            String action = ev.getAction() == null ? "UNKNOWN" : ev.getAction();
            recentAuditActions.merge(action, 1, Integer::sum);
        }

        List<VenueAnalyticsResponse.RecentPublicationSummary> recentPubs = pubPage.items().stream()
                .limit(5)
                .map(p -> new VenueAnalyticsResponse.RecentPublicationSummary(
                        p.getAnnouncementId(),
                        p.getTitle(),
                        p.getCategory(),
                        p.getPriority(),
                        p.getPublishedVersionNumber() == null ? 1 : p.getPublishedVersionNumber(),
                        p.getPublishedAt()))
                .toList();

        int liveSse = sseBroker == null ? 0 : sseBroker.activeConnectionCount(tenantId, venueId);
        OperationalMetricsService.ProcessMetricsSnapshot processMetrics = metricsService == null
                ? new OperationalMetricsService.ProcessMetricsSnapshot(0, 0, 0)
                : metricsService.snapshot();
        if (metricsService != null) {
            metricsService.recordAnalyticsRequest();
        }

        return new VenueAnalyticsResponse(
                tenantId,
                venueId,
                now,
                BOUNDED_QUERY_LIMIT,
                pubPage.items().size(),
                pubPage.lastEvaluatedKey() != null,
                verPage.items().size(),
                verPage.lastEvaluatedKey() != null,
                pendingConflictsCount,
                recPage.lastEvaluatedKey() != null,
                liveSse,
                activeByCategory,
                activeByPriority,
                conflictsByOutcome,
                recentAuditActions,
                recentPubs,
                processMetrics);
    }
}
