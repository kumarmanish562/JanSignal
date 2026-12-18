package com.nobitech.jansignal.auth.api.dto;

import java.util.Set;

public record AccessibleTenantResponse(
        String tenantId,
        String name,
        Set<String> roles,
        int assignedVenueCount) {
}
