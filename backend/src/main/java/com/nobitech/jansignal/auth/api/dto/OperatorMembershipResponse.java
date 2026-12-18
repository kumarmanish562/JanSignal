package com.nobitech.jansignal.auth.api.dto;

import java.util.Set;

public record OperatorMembershipResponse(
        String tenantId,
        String tenantName,
        Set<String> roles,
        Set<String> venueIds,
        String status) {
}
