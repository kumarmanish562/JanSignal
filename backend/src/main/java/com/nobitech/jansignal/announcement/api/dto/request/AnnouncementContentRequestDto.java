package com.nobitech.jansignal.announcement.api.dto.request;

import com.nobitech.jansignal.announcement.domain.AnnouncementPriority;
import com.nobitech.jansignal.common.api.ApiValidationLimits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.Map;

public record AnnouncementContentRequestDto(
        @NotBlank @Size(max = ApiValidationLimits.MAX_TITLE_LENGTH) String title,
        @NotBlank @Size(max = ApiValidationLimits.MAX_MESSAGE_LENGTH) String message,
        String location,
        String scheduledTime,
        String requiredAction,
        @NotNull AnnouncementPriority priority,
        String sourceLanguage,
        Instant expiresAt,
        @Size(max = 20) Map<String, String> domainAttributes
) {
}
