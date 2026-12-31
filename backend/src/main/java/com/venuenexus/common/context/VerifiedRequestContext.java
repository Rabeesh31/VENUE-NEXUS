package com.venuenexus.common.context;

import java.util.UUID;

/**
 * Request identity assembled from server-verified staff or customer authentication state.
 * For staff, tenant and hierarchy scope are copied from the validated JWT contexts. For
 * customers, the session verifier must load an active session and derive its tenant from storage.
 */
public record VerifiedRequestContext(
        UUID tenantId,
        UUID actorId,
        String staffRole,
        UUID organisationId,
        UUID locationId,
        UUID departmentId,
        UUID sessionId
) {
    public static VerifiedRequestContext staff(
            UUID tenantId,
            UUID actorId,
            String role,
            UUID organisationId,
            UUID locationId,
            UUID departmentId) {
        return new VerifiedRequestContext(tenantId, actorId, role, organisationId,
                locationId, departmentId, null);
    }

    public static VerifiedRequestContext customer(UUID tenantId, UUID sessionId) {
        if (tenantId == null || sessionId == null) {
            throw new IllegalArgumentException("Verified customer context requires tenant and session IDs");
        }
        return new VerifiedRequestContext(tenantId, null, null, null, null, null, sessionId);
    }

    public boolean isCustomer() {
        return sessionId != null;
    }
}
