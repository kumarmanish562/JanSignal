package com.nobitech.jansignal.reconciliation.domain;

import com.nobitech.jansignal.announcement.domain.AnnouncementCategory;
import com.nobitech.jansignal.announcement.domain.AnnouncementContent;
import com.nobitech.jansignal.announcement.domain.PublicationStatus;
import com.nobitech.jansignal.announcement.domain.SubjectIdentity;
import com.nobitech.jansignal.announcement.domain.VerificationStatus;

import java.time.Instant;
import java.util.Objects;

public record ReconciliationCandidate(
        String tenantId,
        String venueId,
        String announcementId,
        int versionNumber,
        SubjectIdentity subjectIdentity,
        AnnouncementCategory category,
        AnnouncementContent content,
        String contentFingerprint,
        VerificationStatus verificationStatus,
        PublicationStatus publicationStatus,
        Long publicationRevision,
        Instant sourceOccurredAt,
        Instant receivedAt,
        Instant expiresAt) {

    public ReconciliationCandidate {
        if (tenantId == null || tenantId.isBlank()) {
            throw new IllegalArgumentException("tenantId must not be blank");
        }
        if (venueId == null || venueId.isBlank()) {
            throw new IllegalArgumentException("venueId must not be blank");
        }
        if (announcementId == null || announcementId.isBlank()) {
            throw new IllegalArgumentException("announcementId must not be blank");
        }
        if (versionNumber < 1 || versionNumber > 999_999) {
            throw new IllegalArgumentException("versionNumber must be between 1 and 999999");
        }
        Objects.requireNonNull(category, "category must not be null");
        Objects.requireNonNull(content, "content must not be null");
        Objects.requireNonNull(verificationStatus, "verificationStatus must not be null");
        Objects.requireNonNull(publicationStatus, "publicationStatus must not be null");
        if (publicationStatus == PublicationStatus.PUBLISHED && (publicationRevision == null || publicationRevision < 1)) {
            throw new IllegalArgumentException("Published candidate must preserve positive publicationRevision");
        }
    }
}
