package com.nobitech.jansignal.announcement.api.dto.request;

import jakarta.validation.constraints.NotBlank;

public record VerifyVersionRequest(
        @NotBlank String expectedContentFingerprint,
        String reason
) {
}
