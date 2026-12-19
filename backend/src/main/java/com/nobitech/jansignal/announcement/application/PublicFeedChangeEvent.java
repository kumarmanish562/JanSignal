package com.nobitech.jansignal.announcement.application;

import java.time.Instant;

public record PublicFeedChangeEvent(
        String tenantId,
        String venueId,
        String announcementId,
        String eventType,
        Instant occurredAt) {
}
