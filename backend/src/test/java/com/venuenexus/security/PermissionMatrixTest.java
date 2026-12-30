package com.venuenexus.security;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class PermissionMatrixTest {

    @Test
    void tenantAdminHasTenantAuditVerifyOnly() {
        Set<StaffPermission> perms = RolePermissionMatrix.permissionsForRole(StaffRole.TENANT_ADMIN);
        assertThat(perms).contains(StaffPermission.AUDIT_VERIFY_TENANT);
        assertThat(perms).doesNotContain(StaffPermission.AUDIT_VERIFY_PLATFORM);
    }

    @Test
    void platformAdminHasPlatformAuditVerifyAndNotTenant() {
        Set<StaffPermission> perms = RolePermissionMatrix.permissionsForRole(StaffRole.PLATFORM_ADMIN);
        assertThat(perms).contains(StaffPermission.AUDIT_VERIFY_PLATFORM);
        assertThat(perms).doesNotContain(StaffPermission.AUDIT_VERIFY_TENANT);
    }

    @Test
    void lowerRolesNeverReceiveAuditVerifyPermissions() {
        for (StaffRole role : List.of(StaffRole.STAFF, StaffRole.SUPERVISOR, StaffRole.VENUE_MANAGER)) {
            assertThat(RolePermissionMatrix.hasPermission(role, StaffPermission.AUDIT_VERIFY_TENANT)).isFalse();
            assertThat(RolePermissionMatrix.hasPermission(role, StaffPermission.AUDIT_VERIFY_PLATFORM)).isFalse();
        }
    }
}
