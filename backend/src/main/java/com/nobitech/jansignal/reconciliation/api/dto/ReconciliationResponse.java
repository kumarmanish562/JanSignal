package com.nobitech.jansignal.reconciliation.api.dto;

import java.time.Instant;
import java.util.List;

public record ReconciliationResponse(
        String reconciliationId,
        String status,
        String matchOutcome,
        String resolutionType,
        String selectedAnnouncementId,
        Integer selectedVersion,
        Long expectedPublicationRevision,
        List<String> candidateAnnouncementIds,
        Instant createdAt,
        Instant resolvedAt
) {
}
