package com.nobitech.jansignal.announcement.api.dto.request;

import jakarta.validation.constraints.NotBlank;

public record RejectVersionRequest(
        @NotBlank String reason
) {
}
