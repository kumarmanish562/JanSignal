package com.nobitech.jansignal.announcement.application.command;

public record SupersedePublicationCommand(
                String tenantId,
                String venueId,
                String announcementId,
                int newVersionNumber,
                long expectedAggregateRevision,
                long expectedPublicationRevision,
                String reconciliationId,
                String idempotencyKey) {
}
