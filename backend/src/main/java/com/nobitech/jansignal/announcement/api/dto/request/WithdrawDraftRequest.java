package com.nobitech.jansignal.announcement.api.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

public record WithdrawDraftRequest(
        @Min(1) long expectedDraftRevision,
        @Size(max = 500) String reason) {
}
