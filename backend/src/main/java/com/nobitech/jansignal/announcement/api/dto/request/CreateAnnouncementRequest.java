package com.nobitech.jansignal.announcement.api.dto.request;

import com.nobitech.jansignal.announcement.domain.AnnouncementCategory;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

public record CreateAnnouncementRequest(
        @NotNull AnnouncementCategory category,
        @Valid SubjectRequestDto subject,
        @NotNull @Valid AnnouncementContentRequestDto content
) {
}
