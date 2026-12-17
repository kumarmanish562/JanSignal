package com.nobitech.jansignal.reconciliation.domain;

import java.util.List;
import java.util.Objects;

public record ContradictionDetectionResult(
        ContradictionDetectionStatus status,
        ReconciliationOutcome outcome,
        List<ReconciliationCandidate> conflictingCandidates,
        List<ReconciliationCandidate> authoritativeConflicts,
        List<ContradictionType> contradictionTypes,
        List<FieldDifference> differences,
        List<ReconciliationReasonCode> reasons,
        boolean discoveryIncomplete,
        boolean requiresHumanReview,
        ReconciliationAction recommendedAction) {

    public ContradictionDetectionResult {
        Objects.requireNonNull(status, "status must not be null");
        Objects.requireNonNull(recommendedAction, "recommendedAction must not be null");
        conflictingCandidates = conflictingCandidates == null ? List.of() : List.copyOf(conflictingCandidates);
        authoritativeConflicts = authoritativeConflicts == null ? List.of() : List.copyOf(authoritativeConflicts);
        contradictionTypes = contradictionTypes == null ? List.of() : List.copyOf(contradictionTypes);
        differences = differences == null ? List.of() : List.copyOf(differences);
        reasons = reasons == null ? List.of() : List.copyOf(reasons);
        if (status == ContradictionDetectionStatus.CONTRADICTION_FOUND && !requiresHumanReview) {
            throw new IllegalArgumentException("CONTRADICTION_FOUND must require human review");
        }
    }

    public boolean canAuthorizePublicationMutation() {
        return false;
    }
}
