package com.nobitech.jansignal.reconciliation.domain;

import java.time.Instant;

public record TemporalEvidence(
        Instant sourceOccurredAt,
        Instant receivedAt,
        Instant expiresAt,
        String sourceProvenance,
        boolean sourceTimestampReliable) {

    public static TemporalEvidence fromCandidate(ReconciliationCandidate candidate, boolean reliable) {
        return new TemporalEvidence(
                candidate.sourceOccurredAt(),
                candidate.receivedAt(),
                candidate.expiresAt(),
                reliable ? "VERIFIED_SOURCE" : "UNVERIFIED_OR_MISSING",
                reliable && candidate.sourceOccurredAt() != null);
    }
}
