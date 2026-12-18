package com.nobitech.jansignal.auth.api.dto;

import java.util.Set;

public record EffectivePermissionsResponse(
        String tenantId,
        String venueId,
        Set<String> roles,
        Set<String> permissions) {
}
