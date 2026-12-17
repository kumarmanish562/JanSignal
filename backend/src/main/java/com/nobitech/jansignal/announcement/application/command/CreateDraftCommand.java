package com.nobitech.jansignal.announcement.application.command;

import com.nobitech.jansignal.announcement.domain.AnnouncementCategory;
import com.nobitech.jansignal.announcement.domain.AnnouncementContent;
import com.nobitech.jansignal.announcement.domain.SubjectReference;

public record CreateDraftCommand(
                String tenantId,
                String venueId,
                AnnouncementCategory category,
                SubjectReference subjectReference,
                AnnouncementContent content,
                String idempotencyKey) {
}
