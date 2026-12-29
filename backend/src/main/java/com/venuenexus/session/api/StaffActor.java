package com.venuenexus.session.api;

import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.security.ScopeContext;

import java.util.Set;
import java.util.UUID;

/**
 * Authenticated staff actor performing session confirmation or rejection.
 */
public record StaffActor(
        UUID userId,
        UUID tenantId,
        Set<UUID> venueIds,
        Set<String> roles
) {
    public StaffActor {
        venueIds = venueIds != null ? Set.copyOf(venueIds) : Set.of();
        roles = roles != null ? Set.copyOf(roles) : Set.of();
    }

    public static StaffActor from(ScopeContext.ScopePrincipal principal) {
        if (principal.tenantId() == null) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "Tenant-scoped staff principal required");
        }
        return new StaffActor(principal.userId(), principal.tenantId(), principal.venueIds(), principal.roles());
    }
}
