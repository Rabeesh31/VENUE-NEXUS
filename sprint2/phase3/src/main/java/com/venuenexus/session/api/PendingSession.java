package com.venuenexus.session.api;

import java.time.Instant;
import java.util.UUID;

/**
 * Result of creating a pending customer session, carrying the signed credential (Assumption A5).
 */
public record PendingSession(
        UUID sessionId,
        String credential,
        Instant expiresAt
) {
    public String sessionCredential() {
        return credential;
    }
}
