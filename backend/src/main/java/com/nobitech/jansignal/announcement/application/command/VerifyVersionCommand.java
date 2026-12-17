package com.nobitech.jansignal.announcement.application.command;

public record VerifyVersionCommand(
                String tenantId,
                String venueId,
                String announcementId,
                int versionNumber,
                String expectedContentFingerprint,
                String idempotencyKey) {
}
