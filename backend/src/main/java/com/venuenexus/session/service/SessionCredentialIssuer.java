package com.venuenexus.session.service;

import java.time.Instant;
import java.util.UUID;

/**
 * Port for signing customer session bearer credentials.
 */
@FunctionalInterface
public interface SessionCredentialIssuer {

    String issue(UUID sessionId, UUID tenantId, UUID resourceId, Instant expiresAt);
}
