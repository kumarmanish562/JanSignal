package com.nobitech.jansignal.extraction.domain;

import java.util.List;

public record ExtractedAnnouncementDraft(
        String domain,
        String subjectType,
        String subjectIdentifier,
        String category,
        String title,
        String message,
        String location,
        String scheduledTime,
        String priority,
        String requiredAction,
        String sourceLanguage,
        List<String> missingFields,
        List<String> ambiguousFields) {

    public ExtractedAnnouncementDraft {
        missingFields = missingFields == null ? List.of() : List.copyOf(missingFields);
        ambiguousFields = ambiguousFields == null ? List.of() : List.copyOf(ambiguousFields);
    }
}
