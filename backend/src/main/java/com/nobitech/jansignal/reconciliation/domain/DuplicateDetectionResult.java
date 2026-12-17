package com.nobitech.jansignal.reconciliation.domain;

import java.util.List;
import java.util.Objects;

public record DuplicateDetectionResult(
        DuplicateDetectionStatus status,
        ReconciliationOutcome outcome,
        List<ReconciliationCandidate> matchingCandidates,
        ReconciliationCandidate authoritativeMatch,
        List<ReconciliationReasonCode> reasons,
        boolean discoveryIncomplete,
        boolean requiresHumanReview,
        ReconciliationAction recommendedAction) {

    public DuplicateDetectionResult {
        Objects.requireNonNull(status, "status must not be null");
        Objects.requireNonNull(recommendedAction, "recommendedAction must not be null");
        matchingCandidates = matchingCandidates == null ? List.of() : List.copyOf(matchingCandidates);
        reasons = reasons == null ? List.of() : List.copyOf(reasons);
    }

    public boolean canAuthorizePublicationMutation() {
        return false;
    }
}
