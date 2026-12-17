package com.nobitech.jansignal.reconciliation.domain;

import java.util.List;
import java.util.Objects;

public record TemporalReasoningResult(
        TemporalRelation relation,
        ReconciliationOutcome outcome,
        ReconciliationCandidate referenceCandidate,
        List<ReconciliationReasonCode> reasons,
        boolean requiresHumanReview,
        ReconciliationAction recommendedAction) {

    public TemporalReasoningResult {
        Objects.requireNonNull(relation, "relation must not be null");
        Objects.requireNonNull(recommendedAction, "recommendedAction must not be null");
        reasons = reasons == null ? List.of() : List.copyOf(reasons);
    }

    public boolean canAuthorizePublicationMutation() {
        return false;
    }
}
