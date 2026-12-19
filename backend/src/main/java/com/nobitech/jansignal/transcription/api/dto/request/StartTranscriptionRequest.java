package com.nobitech.jansignal.transcription.api.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record StartTranscriptionRequest(
        @NotBlank @Size(max = 64) String uploadId,
        @NotBlank @Size(max = 16) String languageCode) {
}
