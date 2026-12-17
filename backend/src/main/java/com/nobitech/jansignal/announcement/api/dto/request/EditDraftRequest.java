package com.nobitech.jansignal.announcement.api.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record EditDraftRequest(
        @Positive long expectedDraftRevision,
        @NotNull @Valid AnnouncementContentRequestDto content
) {
}
