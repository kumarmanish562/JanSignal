package com.nobitech.jansignal.reconciliation.domain;

import java.util.List;
import java.util.Objects;

public record FactEquivalenceResult(
        Outcome outcome,
        String leftFactFingerprint,
        String rightFactFingerprint,
        boolean exactContentMatch,
        List<FieldDifference> differences,
        String reason) {

    public enum Outcome {
        EQUIVALENT,
        DIFFERENT,
        INSUFFICIENT_EVIDENCE
    }

    public FactEquivalenceResult {
        Objects.requireNonNull(outcome, "outcome must not be null");
        differences = differences == null ? List.of() : List.copyOf(differences);
    }
}
