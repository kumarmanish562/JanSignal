package com.nobitech.jansignal.announcement.application.result;

import com.nobitech.jansignal.announcement.domain.PublicationStatus;
import com.nobitech.jansignal.announcement.domain.VerificationStatus;

public record AnnouncementOperationResult(
                String announcementId,
                int versionNumber,
                VerificationStatus verificationStatus,
                PublicationStatus publicationStatus,
                long revision,
                boolean idempotentReplay) {
}
