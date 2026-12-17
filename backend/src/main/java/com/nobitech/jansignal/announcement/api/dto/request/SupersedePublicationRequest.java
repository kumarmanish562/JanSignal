package com.nobitech.jansignal.announcement.api.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;

public record SupersedePublicationRequest(
        @NotBlank String reconciliationId,
        @Positive long expectedPublicationRevision,
        @Positive long expectedAggregateRevision
) {
}
