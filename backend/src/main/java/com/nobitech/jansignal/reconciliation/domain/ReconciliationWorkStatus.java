package com.nobitech.jansignal.reconciliation.domain;

public enum ReconciliationWorkStatus {
    PENDING,
    PROCESSING,
    RETRYABLE,
    COMPLETED,
    FAILED_TERMINAL,
    OBSOLETE;

    public boolean isTerminal() {
        return this == COMPLETED || this == FAILED_TERMINAL || this == OBSOLETE;
    }

    public boolean canTransitionTo(ReconciliationWorkStatus target) {
        if (target == null || this.isTerminal()) {
            return false;
        }
        return switch (this) {
            case PENDING, RETRYABLE -> target == PROCESSING || target == COMPLETED || target == OBSOLETE || target == FAILED_TERMINAL;
            case PROCESSING -> target == COMPLETED || target == RETRYABLE || target == FAILED_TERMINAL || target == OBSOLETE;
            default -> false;
        };
    }
}
