package com.nobitech.jansignal.announcement.application.command;

public record PublishAnnouncementCommand(
                String tenantId,
                String venueId,
                String announcementId,
                int versionNumber,
                long expectedAggregateRevision,
                String idempotencyKey) {
}
