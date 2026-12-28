package com.venuenexus.platform.outbox;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.venuenexus.port.OutboxPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Writes module events to the existing PostgreSQL outbox within the caller's transaction.
 */
@Component
public class PlatformOutboxPortAdapter implements OutboxPort {

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public PlatformOutboxPortAdapter(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate);
        this.objectMapper = Objects.requireNonNull(objectMapper);
    }

    @Override
    public void append(OutboxEntry entry) {
        Objects.requireNonNull(entry, "entry must not be null");
        Map<String, Object> envelope = new LinkedHashMap<>();
        if (entry.traceId() != null) {
            envelope.put("traceId", entry.traceId());
        }
        if (entry.actorType() != null) {
            envelope.put("actorType", entry.actorType());
        }
        if (entry.actorId() != null) {
            envelope.put("actorId", entry.actorId());
        }
        envelope.putAll(entry.payload());

        final String payload;
        try {
            payload = objectMapper.writeValueAsString(envelope);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize outbox payload", ex);
        }
        jdbcTemplate.update("""
                INSERT INTO outbox_event (
                    tenant_id, location_id, event_type, aggregate_type, aggregate_id,
                    payload, status, attempts
                ) VALUES (?, ?, ?, ?, ?, ?::jsonb, 'PENDING', 0)
                """,
                entry.tenantId(),
                entry.locationId(),
                entry.eventType(),
                entry.aggregateType(),
                entry.aggregateId(),
                payload);
    }
}
