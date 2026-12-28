package com.venuenexus.session.api;

import java.time.Instant;
import java.util.UUID;

public record PendingActivationView(
        UUID sessionId,
        UUID venueId,
        UUID resourceId,
        String tableName,
        Instant requestedAt,
        String maskedMobile,
        String status,
        Long version
) {
}
