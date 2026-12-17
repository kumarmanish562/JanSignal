package com.nobitech.jansignal.announcement.application.command;

import com.nobitech.jansignal.announcement.domain.AnnouncementContent;

public record CreateCorrectionCommand(
                String tenantId,
                String venueId,
                String announcementId,
                long expectedAggregateRevision,
                AnnouncementContent content,
                String idempotencyKey) {
}
