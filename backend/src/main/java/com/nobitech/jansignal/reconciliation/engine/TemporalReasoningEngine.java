package com.nobitech.jansignal.reconciliation.engine;

import com.nobitech.jansignal.reconciliation.domain.ReconciliationCandidate;
import com.nobitech.jansignal.reconciliation.domain.TemporalEvidence;
import com.nobitech.jansignal.reconciliation.domain.TemporalRelation;

import java.util.Objects;

public final class TemporalReasoningEngine {

    public TemporalRelation compareSourceOrder(
            ReconciliationCandidate incoming,
            TemporalEvidence incomingEvidence,
            ReconciliationCandidate existing,
            TemporalEvidence existingEvidence) {
        Objects.requireNonNull(incoming, "incoming must not be null");
        Objects.requireNonNull(incomingEvidence, "incomingEvidence must not be null");
        Objects.requireNonNull(existing, "existing must not be null");
        Objects.requireNonNull(existingEvidence, "existingEvidence must not be null");

        if (!incoming.tenantId().equals(existing.tenantId())
                || !incoming.venueId().equals(existing.venueId())) {
            return TemporalRelation.UNKNOWN;
        }
        if (incoming.subjectIdentity() == null || existing.subjectIdentity() == null
                || !Objects.equals(incoming.subjectIdentity().subjectType(), existing.subjectIdentity().subjectType())
                || !Objects.equals(incoming.subjectIdentity().subjectIdentifier(), existing.subjectIdentity().subjectIdentifier())
                || !Objects.equals(incoming.subjectIdentity().occurrenceKey(), existing.subjectIdentity().occurrenceKey())) {
            return TemporalRelation.UNKNOWN;
        }

        if (!incomingEvidence.sourceTimestampReliable()
                || !existingEvidence.sourceTimestampReliable()
                || incomingEvidence.sourceOccurredAt() == null
                || existingEvidence.sourceOccurredAt() == null) {
            return TemporalRelation.UNKNOWN;
        }

        int cmp = incomingEvidence.sourceOccurredAt().compareTo(existingEvidence.sourceOccurredAt());
        if (cmp < 0) {
            return TemporalRelation.BEFORE;
        } else if (cmp > 0) {
            return TemporalRelation.AFTER;
        }
        return TemporalRelation.SAME_TIME;
    }
}
