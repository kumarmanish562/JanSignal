package com.nobitech.jansignal.extraction.api.dto.response;

import com.nobitech.jansignal.extraction.domain.ExtractedAnnouncementDraft;
import com.nobitech.jansignal.extraction.domain.ExtractionResult;

import java.util.List;

public record ExtractionResponse(
        ExtractedAnnouncementDraft extracted,
        String sourceText,
        String sourceType,
        String transcriptionId,
        List<String> validationErrors,
        List<String> validationWarnings,
        boolean operatorReviewRequired,
        boolean eligibleForDraftCreation) {

    public static ExtractionResponse from(ExtractionResult result) {
        return new ExtractionResponse(
                result.extracted(),
                result.sourceText(),
                result.sourceType(),
                result.transcriptionId(),
                result.validationErrors(),
                result.validationWarnings(),
                result.operatorReviewRequired(),
                result.eligibleForDraftCreation());
    }
}
