package com.nobitech.jansignal.reconciliation.domain;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

public record ReconciliationResult(
        ReconciliationOutcome outcome,
        ReconciliationCandidate candidate,
        List<ReconciliationCandidate> relevantExistingPublications,
        List<ReconciliationReasonCode> reasons,
        List<FieldDifference> differences,
        ReconciliationAction recommendedAction,
        boolean requiresHumanReview,
        Instant analyzedAt) {

    public ReconciliationResult {
        Objects.requireNonNull(outcome, "outcome must not be null");
        Objects.requireNonNull(candidate, "candidate must not be null");
        Objects.requireNonNull(recommendedAction, "recommendedAction must not be null");
        Objects.requireNonNull(analyzedAt, "analyzedAt must not be null");

        relevantExistingPublications = relevantExistingPublications == null
                ? List.of()
                : List.copyOf(relevantExistingPublications);
        reasons = reasons == null ? List.of() : List.copyOf(reasons);
        differences = differences == null ? List.of() : List.copyOf(differences);

        if (outcome.requiresHumanReview() && !requiresHumanReview) {
            throw new IllegalArgumentException(outcome + " must require human review");
        }
    }

    public boolean canAuthorizePublicationMutation() {
        return false;
    }
}
