package com.nobitech.jansignal.announcement.application.command;

import com.nobitech.jansignal.announcement.domain.AnnouncementContent;

public record EditDraftCommand(
                String tenantId,
                String venueId,
                String announcementId,
                int versionNumber,
                long expectedDraftRevision,
                AnnouncementContent content,
                String idempotencyKey) {
}
