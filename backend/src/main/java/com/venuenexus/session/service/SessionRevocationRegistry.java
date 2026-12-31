package com.venuenexus.session.service;

import java.time.Instant;
import java.time.Duration;
import java.util.UUID;

/**
 * Tracks revoked session credentials until their natural expiry.
 */
@FunctionalInterface
public interface SessionRevocationRegistry {

    void revoke(UUID sessionId, Instant expiresAt);

    default void markPaidHandoff(UUID sessionId, Duration graceDuration) {
        if (graceDuration != null && graceDuration.isPositive()) {
            revoke(sessionId, Instant.now().plus(graceDuration));
        }
    }

    default void revokeOrderView(String jti, Instant expiresAt) {
    }
}
