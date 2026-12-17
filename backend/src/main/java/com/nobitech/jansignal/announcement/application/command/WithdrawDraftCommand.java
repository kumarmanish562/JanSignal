package com.nobitech.jansignal.announcement.application.command;

public record WithdrawDraftCommand(
                String tenantId,
                String venueId,
                String announcementId,
                int versionNumber,
                long expectedDraftRevision,
                String reason,
                String idempotencyKey) {
}
