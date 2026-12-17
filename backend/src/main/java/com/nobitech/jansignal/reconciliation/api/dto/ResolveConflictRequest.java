package com.nobitech.jansignal.reconciliation.api.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;

public record ResolveConflictRequest(
        @NotBlank String resolutionType,
        @NotBlank String selectedAnnouncementId,
        @Min(1) int selectedVersion,
        @Positive long expectedPublicationRevision,
        @NotBlank String reason
) {
}
