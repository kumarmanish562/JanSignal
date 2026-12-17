package com.nobitech.jansignal.announcement.api.dto.request;

import jakarta.validation.constraints.NotBlank;

public record SubjectRequestDto(
        @NotBlank String subjectType,
        String subjectIdentifier,
        @NotBlank String occurrenceKey,
        String displayLabel
) {
}
