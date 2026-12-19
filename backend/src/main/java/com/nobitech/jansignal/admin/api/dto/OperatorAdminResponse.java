package com.nobitech.jansignal.admin.api.dto;

import com.nobitech.jansignal.auth.persistence.OperatorMembershipItem;

import java.time.Instant;
import java.util.Set;

public record OperatorAdminResponse(
        String tenantId,
        String issuer,
        String subject,
        Set<String> roles,
        Set<String> venueIds,
        String status,
        Long membershipRevision,
        Instant createdAt,
        Instant updatedAt) {

    public static OperatorAdminResponse from(OperatorMembershipItem item) {
        return new OperatorAdminResponse(
                item.getTenantId(),
                item.getIssuer(),
                item.getSubject(),
                item.getRoles() == null ? Set.of() : item.getRoles(),
                item.getVenueIds() == null ? Set.of() : item.getVenueIds(),
                item.getStatus(),
                item.getMembershipRevision(),
                item.getCreatedAt(),
                item.getUpdatedAt());
    }
}
