package com.nobitech.jansignal.transcription.domain;

import java.time.Instant;

public record TranscriptionJobRecord(
        String transcriptionId,
        String uploadId,
        String tenantId,
        String venueId,
        String jobName,
        String outputObjectKey,
        String languageCode,
        TranscriptionStatus status,
        String transcript,
        Instant createdAt,
        Instant updatedAt,
        String failureReason) {
}
