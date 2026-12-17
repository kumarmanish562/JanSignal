package com.nobitech.jansignal.announcement.api.dto.response;

import com.nobitech.jansignal.announcement.domain.AnnouncementCategory;
import com.nobitech.jansignal.announcement.domain.AnnouncementPriority;

import java.time.Instant;
import java.util.Map;

public record PublicAnnouncementResponse(
                String announcementId,
                AnnouncementCategory category,
                String title,
                String message,
                String location,
                String scheduledTime,
                String requiredAction,
                AnnouncementPriority priority,
                String language,
                int publishedVersionNumber,
                long publicationRevision,
                Map<String, String> domainAttributes,
                Instant publishedAt,
                Instant expiresAt) {
}
