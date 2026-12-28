package com.venuenexus.session.service;

import java.time.Instant;
import java.util.UUID;

/**
 * Tracks revoked session credentials until their natural expiry.
 */
@FunctionalInterface
public interface SessionRevocationRegistry {

    void revoke(UUID sessionId, Instant expiresAt);
}
