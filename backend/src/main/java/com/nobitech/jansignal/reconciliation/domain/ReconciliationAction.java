package com.nobitech.jansignal.reconciliation.domain;

public enum ReconciliationAction {
    CONTINUE_NORMAL_WORKFLOW,
    FLAG_POSSIBLE_DUPLICATE,
    REVIEW_CONFLICT,
    REVIEW_CORRECTION,
    REVIEW_STALE_INFORMATION,
    REQUEST_CLARIFICATION
}
