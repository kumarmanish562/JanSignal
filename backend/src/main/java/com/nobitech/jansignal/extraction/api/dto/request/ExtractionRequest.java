package com.nobitech.jansignal.extraction.api.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ExtractionRequest(
        @Size(max = 64) String transcriptionId,
        @Size(max = 2000) String text,
        @NotBlank @Size(max = 32) String domain) {

    public boolean hasTranscriptionId() {
        return transcriptionId != null && !transcriptionId.isBlank();
    }

    public boolean hasText() {
        return text != null && !text.isBlank();
    }
}
