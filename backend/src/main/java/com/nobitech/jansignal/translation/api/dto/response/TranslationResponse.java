package com.nobitech.jansignal.translation.api.dto.response;

import com.nobitech.jansignal.translation.domain.AnnouncementTranslationRecord;

import java.time.Instant;

public record TranslationResponse(
        String announcementId,
        int versionNumber,
        String sourceLanguage,
        String targetLanguage,
        String status,
        String translatedTitle,
        String translatedMessage,
        String translatedRequiredAction,
        String translatedLocation,
        String failureReason,
        Instant updatedAt) {

    public static TranslationResponse from(AnnouncementTranslationRecord r) {
        return new TranslationResponse(
                r.announcementId(),
                r.versionNumber(),
                r.sourceLanguage(),
                r.targetLanguage(),
                r.status().name(),
                r.translatedTitle(),
                r.translatedMessage(),
                r.translatedRequiredAction(),
                r.translatedLocation(),
                r.failureReason(),
                r.updatedAt());
    }
}
