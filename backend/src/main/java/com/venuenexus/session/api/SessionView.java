package com.venuenexus.session.api;

import java.time.Instant;
import java.util.UUID;

/**
 * Read-only snapshot of a customer session without raw identifiers or credentials.
 */
public record SessionView(
        UUID sessionId,
        UUID tenantId,
        UUID venueId,
        UUID resourceId,
        String maskedMobile,
        SessionState state,
        EndReason endReason,
        UUID confirmedBy,
        Instant createdAt,
        Instant activatedAt,
        Instant lastActivityAt,
        Instant expiresAt,
        Instant endedAt
) {
}
