package com.nobitech.jansignal.auth.application;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class OperatorPermissionPolicyTests {

    @Test
    void operatorReceivesAuthoringPermissionsWithoutVerifierPermissions() {
        Set<OperatorPermission> permissions = OperatorPermissionPolicy.effectivePermissions(Set.of("OPERATOR"));

        assertThat(permissions).contains(
                OperatorPermission.CREATE_ANNOUNCEMENT,
                OperatorPermission.EDIT_ANNOUNCEMENT,
                OperatorPermission.SUBMIT_ANNOUNCEMENT,
                OperatorPermission.CREATE_CORRECTION,
                OperatorPermission.VIEW_ANNOUNCEMENT_HISTORY,
                OperatorPermission.WITHDRAW_DRAFT);
        assertThat(permissions).doesNotContain(
                OperatorPermission.VERIFY_ANNOUNCEMENT,
                OperatorPermission.PUBLISH_ANNOUNCEMENT,
                OperatorPermission.RESOLVE_CONTRADICTION);
    }

    @Test
    void tenantAdminDoesNotReceiveImplicitVerifierPermissions() {
        Set<OperatorPermission> permissions = OperatorPermissionPolicy.effectivePermissions(Set.of("TENANT_ADMIN"));

        assertThat(permissions).containsExactlyInAnyOrder(
                OperatorPermission.VIEW_ANNOUNCEMENT_HISTORY,
                OperatorPermission.VIEW_VERIFICATION_QUEUE,
                OperatorPermission.VIEW_RECONCILIATION_QUEUE);
        assertThat(permissions).doesNotContain(
                OperatorPermission.VERIFY_ANNOUNCEMENT,
                OperatorPermission.REJECT_ANNOUNCEMENT,
                OperatorPermission.PUBLISH_ANNOUNCEMENT,
                OperatorPermission.APPROVE_SUPERSESSION,
                OperatorPermission.RESOLVE_CONTRADICTION);
    }

    @Test
    void multiRoleMembershipComputesUnionOfPermissions() {
        Set<OperatorPermission> permissions = OperatorPermissionPolicy.effectivePermissions(
                Set.of("OPERATOR", "VERIFIER"));

        assertThat(permissions).contains(
                OperatorPermission.CREATE_ANNOUNCEMENT,
                OperatorPermission.VERIFY_ANNOUNCEMENT,
                OperatorPermission.PUBLISH_ANNOUNCEMENT,
                OperatorPermission.RESOLVE_CONTRADICTION,
                OperatorPermission.WITHDRAW_ANNOUNCEMENT);
    }

    @Test
    void emptyOrNullRolesReturnEmptyPermissions() {
        assertThat(OperatorPermissionPolicy.effectivePermissions(null)).isEmpty();
        assertThat(OperatorPermissionPolicy.effectivePermissions(Set.of())).isEmpty();
    }
}
