package com.nobitech.jansignal.transcription.api.dto.response;

import com.nobitech.jansignal.transcription.domain.TranscriptionJobRecord;

import java.time.Instant;

public record TranscriptionResponse(
        String transcriptionId,
        String uploadId,
        String languageCode,
        String status,
        String transcript,
        Instant createdAt,
        Instant updatedAt,
        String failureReason) {

    public static TranscriptionResponse from(TranscriptionJobRecord record) {
        return new TranscriptionResponse(
                record.transcriptionId(),
                record.uploadId(),
                record.languageCode(),
                record.status().name(),
                record.transcript(),
                record.createdAt(),
                record.updatedAt(),
                record.failureReason());
    }
}
