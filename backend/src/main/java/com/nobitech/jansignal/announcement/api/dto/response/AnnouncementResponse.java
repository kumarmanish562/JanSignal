package com.nobitech.jansignal.announcement.api.dto.response;

import com.nobitech.jansignal.announcement.domain.AnnouncementCategory;
import com.nobitech.jansignal.announcement.domain.SubjectReference;
import com.nobitech.jansignal.venue.domain.DomainType;

import java.time.Instant;

public record AnnouncementResponse(
                String announcementId,
                String tenantId,
                String venueId,
                DomainType domainType,
                AnnouncementCategory category,
                SubjectReference subject,
                int latestCreatedVersion,
                int latestVerifiedVersion,
                int currentlyPublishedVersion,
                long aggregateRevision,
                long publicationSequence,
                Instant createdAt,
                Instant updatedAt) {
}
