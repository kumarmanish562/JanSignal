package com.nobitech.jansignal.announcement.domain;

import com.nobitech.jansignal.venue.domain.DomainType;

import java.time.Instant;

public record Announcement(
                String announcementId,
                String tenantId,
                String venueId,
                DomainType domainType,
                AnnouncementCategory category,
                SubjectReference subjectReference,
                int latestCreatedVersion,
                int latestVerifiedVersion,
                int currentlyPublishedVersion,
                long aggregateRevision,
                long publicationSequence,
                String createdBy,
                Instant createdAt,
                Instant updatedAt) {
}
