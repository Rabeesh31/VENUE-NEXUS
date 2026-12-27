package com.venuenexus.session.api;

import com.venuenexus.security.ScopeContext;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Authenticated staff principal passed across session lifecycle boundaries.
 */
public record StaffActor(
        UUID userId,
        UUID tenantId,
        Set<UUID> venueIds,
        Set<String> roles
) {
    public StaffActor {
        Objects.requireNonNull(userId, "userId must not be null");
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        venueIds = venueIds != null ? Set.copyOf(venueIds) : Set.of();
        roles = roles != null ? Set.copyOf(roles) : Set.of();
    }

    public static StaffActor from(ScopeContext.ScopePrincipal principal) {
        Objects.requireNonNull(principal, "principal must not be null");
        return new StaffActor(principal.userId(), principal.tenantId(), principal.venueIds(), principal.roles());
    }
}
