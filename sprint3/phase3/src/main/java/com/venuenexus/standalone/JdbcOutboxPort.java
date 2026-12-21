package com.venuenexus.standalone;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.venuenexus.port.OutboxPort;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * STAND-IN: replaced by Phase 1 {@code OutboxEventRepository} adapter on merge.
 *
 * <p>Writes outbox events to the V4-aligned {@code outbox_event} schema using the shared
 * {@link JdbcTemplate} DataSource so rows commit or roll back atomically with {@code customer_session}.
 */
@Component
@Profile({"standalone", "test"})
public class JdbcOutboxPort implements OutboxPort {

    private static final String INSERT_SQL = """
            INSERT INTO outbox_event (
                id, tenant_id, location_id, event_type, aggregate_type, aggregate_id, payload, status, attempts, created_at
            )
            VALUES (?, ?, ?, ?, ?, ?, ?::jsonb, 'PENDING', 0, ?)
            """;

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public JdbcOutboxPort(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    @Override
    public void append(OutboxPort.OutboxEntry message) {
        Map<String, Object> envelopePayload = new LinkedHashMap<>(message.payload());
        if (message.traceId() != null && !message.traceId().isBlank()) {
            envelopePayload.putIfAbsent("traceId", message.traceId());
        }
        String payloadJson = serializeJson(envelopePayload);
        jdbcTemplate.update(
                INSERT_SQL,
                UUID.randomUUID(),
                message.tenantId(),
                message.locationId(),
                message.eventType(),
                message.aggregateType(),
                message.aggregateId(),
                payloadJson,
                Timestamp.from(Instant.now())
        );
    }

    private String serializeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize stand-in outbox payload", ex);
        }
    }
}
