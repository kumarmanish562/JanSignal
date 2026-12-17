package com.nobitech.jansignal.announcement.api.dto.request;

import jakarta.validation.constraints.Positive;

public record PublishAnnouncementRequest(
        @Positive long expectedAggregateRevision
) {
}
