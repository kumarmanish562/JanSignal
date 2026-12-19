package com.nobitech.jansignal.speech.domain;

import java.time.Instant;

public record AnnouncementSpeechRecord(
        String tenantId,
        String venueId,
        String announcementId,
        int versionNumber,
        String language,
        String voiceId,
        String engine,
        String sourceFingerprint,
        String s3Key,
        SpeechSynthesisStatus status,
        String failureReason,
        Instant createdAt,
        Instant updatedAt) {
}
