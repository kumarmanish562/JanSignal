package com.nobitech.jansignal.reconciliation.domain;

public enum ReconciliationOutcome {
    NEW_ANNOUNCEMENT,
    EXACT_DUPLICATE,
    SEMANTIC_DUPLICATE,
    COMPATIBLE_UPDATE,
    CONTRADICTION,
    CORRECTION_CANDIDATE,
    STALE_INFORMATION,
    AMBIGUOUS;

    public boolean requiresHumanReview() {
        return this == CONTRADICTION
                || this == CORRECTION_CANDIDATE
                || this == AMBIGUOUS;
    }

    public boolean canDirectlyPublish() {
        return false;
    }
}
