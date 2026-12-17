package com.nobitech.jansignal.announcement.application.command;

public record WithdrawPublicationCommand(
                String tenantId,
                String venueId,
                String announcementId,
                int expectedVersionNumber,
                long expectedAggregateRevision,
                long expectedPublicationRevision,
                String reason,
                String idempotencyKey) {
}
