package com.nobitech.jansignal.translation.domain;

import java.time.Instant;

public record AnnouncementTranslationRecord(
        String tenantId,
        String venueId,
        String announcementId,
        int versionNumber,
        String sourceLanguage,
        String targetLanguage,
        String sourceFingerprint,
        String translatedTitle,
        String translatedMessage,
        String translatedRequiredAction,
        String translatedLocation,
        TranslationStatus status,
        String failureReason,
        Instant createdAt,
        Instant updatedAt) {
}
