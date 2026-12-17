package com.nobitech.jansignal.announcement.application.command;

public record RejectVersionCommand(
                String tenantId,
                String venueId,
                String announcementId,
                int versionNumber,
                String reason,
                String idempotencyKey) {
}
