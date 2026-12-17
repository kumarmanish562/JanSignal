package com.nobitech.jansignal.announcement.domain;

public record SubjectReference(
        String subjectType,
        String subjectIdentifier,
        String occurrenceKey,
        String displayLabel
) {
    public SubjectReference {
        if (subjectType == null || subjectType.isBlank()) {
            throw new IllegalArgumentException("subjectType must not be null or blank");
        }
        subjectType = subjectType.trim();
        subjectIdentifier = subjectIdentifier == null ? null : subjectIdentifier.trim();
        occurrenceKey = occurrenceKey == null ? null : occurrenceKey.trim();
        displayLabel = displayLabel == null ? null : displayLabel.trim();

        if (!"GENERAL".equalsIgnoreCase(subjectType)) {
            if (subjectIdentifier == null || subjectIdentifier.isBlank()) {
                throw new IllegalArgumentException("subjectIdentifier is required for non-GENERAL subjectType: " + subjectType);
            }
            if (occurrenceKey == null || occurrenceKey.isBlank()) {
                throw new IllegalArgumentException("occurrenceKey is required for non-GENERAL subjectType: " + subjectType);
            }
        } else if (occurrenceKey == null || occurrenceKey.isBlank()) {
            throw new IllegalArgumentException("occurrenceKey must not be null or blank");
        }
    }

    public boolean isGeneral() {
        return "GENERAL".equalsIgnoreCase(subjectType);
    }
}
