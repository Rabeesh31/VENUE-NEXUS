package com.venuenexus.session.controller;

import java.time.Instant;
import java.util.UUID;

/**
 * Staff pending confirmation list item.
 */
public record PendingSessionItem(
        UUID sessionId,
        String tableName,
        Instant requestedAt,
        String mobileMasked
) {
}
