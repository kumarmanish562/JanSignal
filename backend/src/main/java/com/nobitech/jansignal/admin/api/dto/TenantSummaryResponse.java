package com.nobitech.jansignal.admin.api.dto;

import com.nobitech.jansignal.venue.persistence.TenantItem;

import java.time.Instant;

public record TenantSummaryResponse(
        String tenantId,
        String name,
        String status,
        Long revision,
        Instant createdAt,
        Instant updatedAt) {

    public static TenantSummaryResponse from(TenantItem item) {
        return new TenantSummaryResponse(
                item.getTenantId(),
                item.getName(),
                item.getStatus(),
                item.getRevision(),
                item.getCreatedAt(),
                item.getUpdatedAt());
    }
}
