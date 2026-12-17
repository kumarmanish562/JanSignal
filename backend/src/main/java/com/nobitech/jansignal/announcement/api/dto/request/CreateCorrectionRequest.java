package com.nobitech.jansignal.announcement.api.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record CreateCorrectionRequest(
        @Positive long expectedAggregateRevision,
        @NotNull @Valid AnnouncementContentRequestDto content
) {
}
