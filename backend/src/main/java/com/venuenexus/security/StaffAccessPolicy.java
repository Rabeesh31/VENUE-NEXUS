package com.venuenexus.security;

import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Service-layer tenant, role, and venue scope enforcement.
 */
@Component
public class StaffAccessPolicy {

    public void assertCanActOnVenueSession(
            UUID actorTenantId,
            Set<UUID> actorVenueIds,
            Set<String> actorRoles,
            UUID recordTenantId,
            UUID targetVenueId) {
        assertSameTenant(actorTenantId, recordTenantId);
        assertVenueAllowed(actorRoles, actorVenueIds, targetVenueId);
    }

    public void assertSameTenant(UUID callerTenantId, UUID recordTenantId) {
        if (callerTenantId == null || !Objects.equals(callerTenantId, recordTenantId)) {
            throw new ApiException(ErrorCode.SESSION_NOT_FOUND, "Session not found");
        }
    }

    public void assertVenueAllowed(Set<String> roles, Set<UUID> allowedVenueIds, UUID targetVenueId) {
        if (roles == null || roles.isEmpty()) {
            throw new ApiException(ErrorCode.FORBIDDEN, "Access denied");
        }
        if (roles.contains(StaffRole.PLATFORM_ADMIN.name())) {
            throw new ApiException(ErrorCode.FORBIDDEN, "Platform admins cannot access venue sessions");
        }
        if (roles.contains(StaffRole.TENANT_ADMIN.name())) {
            return;
        }
        boolean hasVenueRole = roles.contains(StaffRole.VENUE_MANAGER.name())
                || roles.contains(StaffRole.SUPERVISOR.name())
                || roles.contains(StaffRole.STAFF.name());
        if (!hasVenueRole) {
            throw new ApiException(ErrorCode.FORBIDDEN, "Access denied");
        }
        if (targetVenueId == null || allowedVenueIds == null || !allowedVenueIds.contains(targetVenueId)) {
            throw new ApiException(ErrorCode.FORBIDDEN, "Staff member is not assigned to this venue");
        }
    }

    public void assertCanManageQr(ScopeContext.ScopePrincipal principal, UUID recordTenantId, UUID targetVenueId) {
        if (principal == null || principal.tenantId() == null || !Objects.equals(principal.tenantId(), recordTenantId)) {
            throw new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Resource not found");
        }
        if (principal.isPlatformAdmin()) {
            throw new ApiException(ErrorCode.FORBIDDEN, "Platform admins cannot manage venue QR codes");
        }
        if (principal.isTenantAdmin()) {
            return;
        }
        if (!principal.hasRole(StaffRole.VENUE_MANAGER)) {
            throw new ApiException(ErrorCode.FORBIDDEN, "Access denied");
        }
        if (targetVenueId == null || !principal.venueIds().contains(targetVenueId)) {
            throw new ApiException(ErrorCode.FORBIDDEN, "Staff member is not assigned to this venue");
        }
    }
}
