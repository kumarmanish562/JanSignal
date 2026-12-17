package com.nobitech.jansignal.announcement.api.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record WithdrawPublicationRequest(
        @Min(1) long expectedAggregateRevision,
        @Min(1) long expectedPublicationRevision,
        @NotBlank @Size(max = 500) String reason) {
}
