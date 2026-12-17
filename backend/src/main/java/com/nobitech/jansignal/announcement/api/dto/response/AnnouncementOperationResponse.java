package com.nobitech.jansignal.announcement.api.dto.response;

import com.nobitech.jansignal.announcement.domain.PublicationStatus;
import com.nobitech.jansignal.announcement.domain.VerificationStatus;

public record AnnouncementOperationResponse(
        String announcementId,
        int versionNumber,
        VerificationStatus verificationStatus,
        PublicationStatus publicationStatus,
        long revision,
        boolean idempotentReplay
) {
}
