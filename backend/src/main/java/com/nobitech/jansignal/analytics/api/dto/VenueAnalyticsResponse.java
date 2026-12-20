package com.nobitech.jansignal.analytics.api.dto;

import com.nobitech.jansignal.observability.OperationalMetricsService;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public record VenueAnalyticsResponse(
        String tenantId,
        String venueId,
        Instant generatedAt,
        int boundedQueryLimit,
        int activePublicationsCount,
        boolean activePublicationsTruncated,
        int pendingVerificationCount,
        boolean pendingVerificationTruncated,
        int pendingConflictsCount,
        boolean pendingConflictsTruncated,
        int liveSseConnections,
        Map<String, Integer> activeByCategory,
        Map<String, Integer> activeByPriority,
        Map<String, Integer> conflictsByOutcome,
        Map<String, Integer> recentAuditActions,
        List<RecentPublicationSummary> recentPublications,
        OperationalMetricsService.ProcessMetricsSnapshot processMetrics) {

    public record RecentPublicationSummary(
            String announcementId,
            String title,
            String category,
            String priority,
            int publishedVersionNumber,
            Instant publishedAt) {
    }
}
