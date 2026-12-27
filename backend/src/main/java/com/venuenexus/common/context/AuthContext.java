package com.venuenexus.common.context;

import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;

import java.util.Set;
import java.util.UUID;

/**
 * Verified caller identity passed from the authentication layer to API handlers.
 */
public record AuthContext(
        UUID tenantId,
        UUID actorId,
        String role,
        Set<UUID> allowedVenueIds,
        UUID sessionId
) {
    public AuthContext {
        allowedVenueIds = allowedVenueIds == null ? Set.of() : Set.copyOf(allowedVenueIds);
    }

    public void requireVenueAccess(UUID venueId) {
        if (!allowedVenueIds.isEmpty() && (venueId == null || !allowedVenueIds.contains(venueId))) {
            throw new ApiException(ErrorCode.LOCATION_SCOPE_VIOLATION, "Caller is not authorized for the requested venue.");
        }
    }
}
