package com.nobitech.jansignal.announcement.validation;

import java.util.List;

public record ValidationResult(List<ValidationViolation> violations) {
    public ValidationResult {
        violations = violations == null ? List.of() : List.copyOf(violations);
    }

    public boolean isValid() {
        return violations.isEmpty();
    }

    public static ValidationResult ok() {
        return new ValidationResult(List.of());
    }
}
