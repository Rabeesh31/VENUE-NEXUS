package com.venuenexus.session.service;

import java.time.Instant;
import java.util.UUID;

/**
 * Internal abstraction for revoking customer session credentials upon closure.
 * Replaced by the Redis revocation set implementation in Stage 4.
 */
public interface SessionRevocationRegistry {

    void revoke(UUID sessionId, Instant expiresAt);
}
