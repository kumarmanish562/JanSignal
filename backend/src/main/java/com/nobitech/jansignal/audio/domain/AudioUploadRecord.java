package com.nobitech.jansignal.audio.domain;

import java.time.Instant;

public record AudioUploadRecord(
        String uploadId,
        String tenantId,
        String venueId,
        AudioFormat audioFormat,
        String contentType,
        long fileSizeBytes,
        String objectKey,
        String status,
        Instant createdAt) {
}
