package com.venuenexus.session.api;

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
}
