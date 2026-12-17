package com.nobitech.jansignal.announcement.application.command;

public record SubmitAnnouncementCommand(
                String tenantId,
                String venueId,
                String announcementId,
                int versionNumber,
                long expectedDraftRevision,
                String idempotencyKey) {
}
