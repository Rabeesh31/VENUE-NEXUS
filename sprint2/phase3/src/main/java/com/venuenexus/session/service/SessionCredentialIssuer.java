package com.venuenexus.session.service;

import java.time.Instant;
import java.util.UUID;

/**
 * Internal abstraction for issuing signed customer session credentials.
 * Replaced by the Nimbus HS256 implementation in Stage 4.
 */
public interface SessionCredentialIssuer {

    String issue(UUID sessionId, UUID tenantId, UUID resourceId, Instant expiresAt);
}
