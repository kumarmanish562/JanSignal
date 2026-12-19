package com.nobitech.jansignal.admin.api.dto;

import com.nobitech.jansignal.venue.persistence.VenueItem;

import java.time.Instant;
import java.util.List;

public record VenueAdminResponse(
        String tenantId,
        String venueId,
        String name,
        String domainType,
        String timezone,
        String defaultLanguage,
        List<String> supportedLanguages,
        String qrOrSlug,
        String status,
        Long revision,
        Instant createdAt,
        Instant updatedAt) {

    public static VenueAdminResponse from(VenueItem item) {
        return new VenueAdminResponse(
                item.getTenantId(),
                item.getVenueId(),
                item.getName(),
                item.getDomainType(),
                item.getTimezone(),
                item.getDefaultLanguage(),
                item.getSupportedLanguages() == null ? List.of("en") : item.getSupportedLanguages(),
                item.getQrOrSlug(),
                item.getStatus(),
                item.getRevision(),
                item.getCreatedAt(),
                item.getUpdatedAt());
    }
}
