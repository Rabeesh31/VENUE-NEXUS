package com.venuenexus.security;

import com.venuenexus.common.ApiException;
import com.venuenexus.common.ErrorCode;
import com.venuenexus.session.api.StaffActor;
import org.springframework.stereotype.Component;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Service-layer tenant and venue scope enforcement (Assumption A3).
 */
@Component
public class StaffAccessPolicy {

    /**
     * Verifies that the authenticated {@link StaffActor} belongs to the session's tenant and
     * has permission to read or mutate sessions at {@code targetVenueId}.
     *
     * <p>Cross-tenant records fail with 404 ({@link ErrorCode#SESSION_NOT_FOUND}); unauthorized
     * roles or unpermitted venues within the same tenant fail with 403 ({@link ErrorCode#FORBIDDEN}).
     */
    public void assertCanActOnVenueSession(StaffActor actor, UUID recordTenantId, UUID targetVenueId) {
        Objects.requireNonNull(actor, "actor must not be null");
        assertSameTenant(actor.tenantId(), recordTenantId);
        assertVenueAllowed(actor.roles(), actor.venueIds(), targetVenueId);
    }

    /**
     * Enforces tenant isolation: a record belonging to another tenant returns 404.
     */
    public void assertSameTenant(UUID callerTenantId, UUID recordTenantId) {
        if (callerTenantId == null || !Objects.equals(callerTenantId, recordTenantId)) {
            throw new ApiException(ErrorCode.SESSION_NOT_FOUND, "Session not found");
        }
    }

    /**
     * Enforces role and venue scope per Assumption A3.
     */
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
}
