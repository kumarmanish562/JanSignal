package com.nobitech.jansignal.extraction.domain;

import java.util.List;

public record ExtractionResult(
        ExtractedAnnouncementDraft extracted,
        String sourceText,
        String sourceType,
        String transcriptionId,
        String modelId,
        List<String> validationErrors,
        List<String> validationWarnings,
        boolean operatorReviewRequired,
        boolean eligibleForDraftCreation) {

    public ExtractionResult {
        validationErrors = validationErrors == null ? List.of() : List.copyOf(validationErrors);
        validationWarnings = validationWarnings == null ? List.of() : List.copyOf(validationWarnings);
    }
}
