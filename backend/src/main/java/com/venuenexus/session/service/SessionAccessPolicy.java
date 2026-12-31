package com.venuenexus.session.service;

import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.security.StaffRole;
import com.venuenexus.security.RolePermissionMatrix;
import com.venuenexus.security.StaffPermission;
import com.venuenexus.session.api.StaffActor;
import org.springframework.stereotype.Component;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Service-layer tenant and venue scope enforcement for session operations.
 * Cross-tenant access yields 404 ({@link ErrorCode#SESSION_NOT_FOUND}); unauthorized roles
 * or unassigned venues within the same tenant yield 403 ({@link ErrorCode#ACCESS_DENIED}).
 */
@Component
public class SessionAccessPolicy {

    public void assertCanActOnVenueSession(StaffActor actor, UUID recordTenantId, UUID targetVenueId) {
        Objects.requireNonNull(actor, "actor must not be null");
        assertSameTenant(actor.tenantId(), recordTenantId);
        assertVenueAllowed(actor.roles(), actor.venueIds(), targetVenueId);
    }

    public void assertCanRecoverSession(StaffActor actor) {
        boolean hasRecoveryPermission = actor.roles().contains(StaffPermission.OPS_RECOVER.name())
                || RolePermissionMatrix.permissionsForRoleNames(actor.roles())
                        .contains(StaffPermission.OPS_RECOVER);
        if (!hasRecoveryPermission) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "Session recovery permission is required");
        }
    }

    public void assertSameTenant(UUID callerTenantId, UUID recordTenantId) {
        if (callerTenantId == null || !Objects.equals(callerTenantId, recordTenantId)) {
            throw new ApiException(ErrorCode.SESSION_NOT_FOUND, "Session not found");
        }
    }

    public void assertVenueAllowed(Set<String> roles, Set<UUID> allowedVenueIds, UUID targetVenueId) {
        if (roles == null || roles.isEmpty()) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "Access denied");
        }
        if (roles.contains(StaffRole.PLATFORM_ADMIN.name())) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "Platform admins cannot access venue sessions");
        }
        if (roles.contains(StaffRole.TENANT_ADMIN.name())) {
            return;
        }
        boolean hasVenueRole = roles.contains(StaffRole.VENUE_MANAGER.name())
                || roles.contains(StaffRole.SUPERVISOR.name())
                || roles.contains(StaffRole.STAFF.name());
        if (!hasVenueRole) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "Access denied");
        }
        if (targetVenueId == null || allowedVenueIds == null || !allowedVenueIds.contains(targetVenueId)) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "Staff member is not assigned to this venue");
        }
    }
}
