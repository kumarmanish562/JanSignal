package com.nobitech.jansignal.reconciliation.api.dto;

import com.nobitech.jansignal.announcement.api.dto.response.AnnouncementVersionResponse;
import com.nobitech.jansignal.announcement.api.dto.response.PublicAnnouncementResponse;
import com.nobitech.jansignal.reconciliation.domain.FieldDifference;

import java.util.List;

public record ReconciliationComparisonResponse(
        String reconciliationId,
        String status,
        String matchOutcome,
        Long expectedPublicationRevision,
        PublicAnnouncementResponse authoritativePublication,
        AnnouncementVersionResponse candidateVersion,
        List<FieldDifference> fieldDifferences
) {
}
