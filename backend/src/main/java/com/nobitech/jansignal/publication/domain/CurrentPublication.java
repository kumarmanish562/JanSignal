package com.nobitech.jansignal.publication.domain;

import com.nobitech.jansignal.announcement.domain.AnnouncementCategory;
import com.nobitech.jansignal.announcement.domain.AnnouncementContent;
import com.nobitech.jansignal.announcement.domain.SubjectReference;

import java.time.Instant;

public record CurrentPublication(
        String announcementId,
        String tenantId,
        String venueId,
        int publishedVersionNumber,
        long publicationRevision,
        AnnouncementCategory category,
        AnnouncementContent content,
        SubjectReference subjectReference,
        String sourceContentFingerprint,
        Instant publishedAt) {
}
