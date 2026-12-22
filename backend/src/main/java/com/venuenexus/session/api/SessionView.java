package com.venuenexus.session.api;

import com.venuenexus.session.entity.SessionEndReason;
import com.venuenexus.session.entity.SessionState;
import java.time.Instant;
import java.util.UUID;

/**
 * Immutable read projection of {@link com.venuenexus.session.entity.CustomerSession}.
 */
public record SessionView(
        UUID sessionId,
        UUID tenantId,
        UUID venueId,
        UUID resourceId,
        UUID qrCredentialId,
        UUID otpChallengeId,
        String mobileMasked,
        SessionState state,
        UUID confirmedBy,
        Instant activatedAt,
        Instant lastActivityAt,
        Instant expiresAt,
        Instant endedAt,
        SessionEndReason endReason,
        Long version,
        Instant createdAt
) {
}
