package com.nobitech.jansignal.audio.api.dto.response;

import com.nobitech.jansignal.audio.domain.AudioUploadRecord;

import java.time.Instant;

public record AudioUploadResponse(
        String uploadId,
        String venueId,
        String audioFormat,
        String contentType,
        long fileSizeBytes,
        String status,
        Instant createdAt) {

    public static AudioUploadResponse from(AudioUploadRecord record) {
        return new AudioUploadResponse(
                record.uploadId(),
                record.venueId(),
                record.audioFormat().name(),
                record.contentType(),
                record.fileSizeBytes(),
                record.status(),
                record.createdAt());
    }
}
