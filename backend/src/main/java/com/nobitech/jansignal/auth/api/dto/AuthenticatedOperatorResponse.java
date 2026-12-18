package com.nobitech.jansignal.auth.api.dto;

public record AuthenticatedOperatorResponse(
        String subject,
        String issuer,
        boolean authenticated,
        boolean hasActiveMembership,
        String displayName,
        String email) {
}
