package com.venuenexus.session.service;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Session credential and order-view credential revocation registry abstraction.
 */
public interface SessionRevocationRegistry {

    void revoke(UUID sessionId, Instant expiresAt);

    default void markPaidHandoff(UUID sessionId, Duration graceDuration) {
        revoke(sessionId, Instant.now().plus(graceDuration));
    }

    default void revokeOrderView(String jti, Instant expiresAt) {
        // Optional for test doubles that do not test order-view revocation.
    }
}
