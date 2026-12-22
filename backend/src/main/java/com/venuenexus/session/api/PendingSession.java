package com.venuenexus.session.api;

import java.time.Instant;
import java.util.UUID;

/**
 * Result of creating a pending customer session, carrying the signed session credential.
 */
public record PendingSession(
        UUID sessionId,
        String sessionCredential,
        Instant expiresAt
) {
}
