package com.nobitech.jansignal.reconciliation.domain;

public record CorrectionEvidence(
        boolean explicitCorrectionIndicator,
        String targetAnnouncementId,
        Integer targetVersionNumber,
        boolean sameAggregateUpdate) {
}
