package com.nobitech.jansignal.announcement.api.dto.response;

import com.nobitech.jansignal.announcement.domain.AnnouncementPriority;
import com.nobitech.jansignal.announcement.domain.PublicationStatus;
import com.nobitech.jansignal.announcement.domain.VerificationStatus;

import java.time.Instant;
import java.util.Map;

public record AnnouncementVersionResponse(
                String announcementId,
                int versionNumber,
                String title,
                String message,
                String location,
                String scheduledTime,
                String requiredAction,
                AnnouncementPriority priority,
                String language,
                Map<String, String> domainAttributes,
                VerificationStatus verificationStatus,
                PublicationStatus publicationStatus,
                String contentFingerprint,
                long draftRevision,
                Instant expiresAt,
                Instant createdAt) {
}
