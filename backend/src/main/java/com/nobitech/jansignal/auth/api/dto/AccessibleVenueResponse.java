package com.nobitech.jansignal.auth.api.dto;

import java.util.Set;

public record AccessibleVenueResponse(
        String venueId,
        String tenantId,
        String name,
        String domainType,
        String qrSlug,
        String timezone,
        String defaultLanguage,
        Set<String> roles) {
}
