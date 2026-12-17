package com.nobitech.jansignal.announcement.domain;

import java.time.Instant;
import java.util.Map;

public record AnnouncementContent(
        String title,
        String message,
        String location,
        String scheduledTime,
        String requiredAction,
        AnnouncementPriority priority,
        String language,
        Map<String, String> domainAttributes,
        Instant expiresAt) {
    public AnnouncementContent {
        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("title must not be null or blank");
        }
        if (message == null || message.isBlank()) {
            throw new IllegalArgumentException("message must not be null or blank");
        }
        if (priority == null) {
            priority = AnnouncementPriority.NORMAL;
        }
        domainAttributes = domainAttributes == null ? Map.of() : Map.copyOf(domainAttributes);
    }
}
