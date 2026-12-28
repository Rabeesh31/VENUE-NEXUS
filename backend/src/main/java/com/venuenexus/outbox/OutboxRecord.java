package com.venuenexus.outbox;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Projection of an {@code outbox_event} row matching Flyway V4 schema.
 */
public record OutboxRecord(
        UUID id,
        UUID tenantId,
        UUID locationId,
        String eventType,
        String aggregateType,
        String aggregateId,
        String payload,
        String status,
        int attempts,
        OffsetDateTime lastAttemptAt,
        OffsetDateTime publishedAt,
        OffsetDateTime createdAt
) {
}

