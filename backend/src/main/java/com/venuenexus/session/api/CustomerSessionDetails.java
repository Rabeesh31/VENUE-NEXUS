package com.venuenexus.session.api;

import java.util.UUID;

public record CustomerSessionDetails(
        UUID sessionId,
        UUID venueId,
        String venueName,
        UUID resourceId,
        String resourceName,
        String state,
        long idleExpiresInSeconds
) {
}
