package com.nobitech.jansignal.announcement.domain;

import java.time.Instant;

public record AnnouncementVersion(
        String announcementId,
        int versionNumber,
        AnnouncementContent content,
        VerificationStatus verificationStatus,
        PublicationStatus publicationStatus,
        String contentFingerprint,
        long draftRevision,
        VerificationDecision verificationDecision,
        String createdBy,
        Instant createdAt) {
    public AnnouncementVersion {
        if (versionNumber < 1) {
            throw new IllegalArgumentException("versionNumber must be >= 1");
        }
        if (content == null) {
            throw new IllegalArgumentException("content must not be null");
        }
        if (verificationStatus == null || publicationStatus == null) {
            throw new IllegalArgumentException("statuses must not be null");
        }
    }
}
