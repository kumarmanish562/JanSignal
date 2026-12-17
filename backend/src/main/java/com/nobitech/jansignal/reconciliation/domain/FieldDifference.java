package com.nobitech.jansignal.reconciliation.domain;

import java.util.Objects;

public record FieldDifference(
        String field,
        String currentValue,
        String candidateValue,
        String differenceType,
        boolean requiresReview) {

    public FieldDifference {
        if (field == null || field.isBlank()) {
            throw new IllegalArgumentException("field must not be blank");
        }
        Objects.requireNonNull(differenceType, "differenceType must not be null");
    }
}
