package com.nobitech.jansignal.auth.application;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Deterministic role-to-operation permission mapping for frontend presentation.
 * Server-side authorization continues to be enforced independently by VenueAuthorizationService.
 */
public final class OperatorPermissionPolicy {

    private static final Map<String, Set<OperatorPermission>> ROLE_PERMISSIONS = Map.of(
            "OPERATOR", EnumSet.of(
                    OperatorPermission.CREATE_ANNOUNCEMENT,
                    OperatorPermission.EDIT_ANNOUNCEMENT,
                    OperatorPermission.SUBMIT_ANNOUNCEMENT,
                    OperatorPermission.CREATE_CORRECTION,
                    OperatorPermission.VIEW_ANNOUNCEMENT_HISTORY,
                    OperatorPermission.WITHDRAW_DRAFT),
            "VERIFIER", EnumSet.of(
                    OperatorPermission.VIEW_ANNOUNCEMENT_HISTORY,
                    OperatorPermission.VERIFY_ANNOUNCEMENT,
                    OperatorPermission.REJECT_ANNOUNCEMENT,
                    OperatorPermission.VIEW_VERIFICATION_QUEUE,
                    OperatorPermission.VIEW_RECONCILIATION_QUEUE,
                    OperatorPermission.RESOLVE_CONTRADICTION,
                    OperatorPermission.PUBLISH_ANNOUNCEMENT,
                    OperatorPermission.APPROVE_SUPERSESSION,
                    OperatorPermission.WITHDRAW_ANNOUNCEMENT),
            "TENANT_ADMIN", EnumSet.of(
                    OperatorPermission.VIEW_ANNOUNCEMENT_HISTORY,
                    OperatorPermission.VIEW_VERIFICATION_QUEUE,
                    OperatorPermission.VIEW_RECONCILIATION_QUEUE));

    private OperatorPermissionPolicy() {
    }

    public static Set<OperatorPermission> effectivePermissions(Set<String> roles) {
        if (roles == null || roles.isEmpty()) {
            return Collections.emptySet();
        }
        EnumSet<OperatorPermission> effective = EnumSet.noneOf(OperatorPermission.class);
        for (String role : roles) {
            if (role != null) {
                Set<OperatorPermission> mapped = ROLE_PERMISSIONS.get(role.trim().toUpperCase());
                if (mapped != null) {
                    effective.addAll(mapped);
                }
            }
        }
        return Collections.unmodifiableSet(effective);
    }

    public static Set<String> effectivePermissionNames(Set<String> roles) {
        return effectivePermissions(roles).stream()
                .map(Enum::name)
                .collect(Collectors.toUnmodifiableSet());
    }
}
