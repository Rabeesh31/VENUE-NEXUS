package com.venuenexus.port;

import java.util.Map;
import java.util.UUID;

/**
 * Port for appending transactional outbox events in the same database transaction as state changes.
 * Replaced by the team's outbox module on merge.
 */
public interface OutboxPort {

    void append(OutboxEntry entry);

    record OutboxEntry(
            UUID tenantId,
            UUID locationId,
            String eventType,
            String aggregateType,
            String aggregateId,
            String traceId,
            String actorType,
            String actorId,
            Map<String, Object> payload
    ) {
        public OutboxEntry {
            payload = payload != null ? Map.copyOf(payload) : Map.of();
        }
    }
}
