package com.venuenexus.standalone;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.venuenexus.port.AuditPort;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;

/**
 * STAND-IN: replaced by Phase 1 {@code AuditLogService} adapter on merge.
 *
 * <p>Writes audit records to the V4-aligned {@code audit_log} schema using the shared
 * {@link JdbcTemplate} DataSource so inserts participate in {@code SessionService}'s DB transaction.
 */
@Component
@Profile({"standalone", "test"})
public class JdbcAuditPort implements AuditPort {

    private static final String GENESIS_HASH = "0".repeat(64);
    private static final String INSERT_SQL = """
            INSERT INTO audit_log (
                id, tenant_id, user_id, tenant_sequence, event_type, outcome,
                trace_id, event_detail, previous_row_hash, current_row_hash, created_at
            )
            VALUES (?, ?, ?, nextval('standin_audit_seq'), ?, ?, ?, ?::jsonb, ?, ?, ?)
            """;

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public JdbcAuditPort(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    @Override
    public void record(AuditPort.AuditEntry entry) {
        UUID id = UUID.randomUUID();
        String detailJson = serializeJson(entry.details());
        String traceId = (entry.traceId() == null || entry.traceId().isBlank()) ? "no-trace" : entry.traceId();
        String rowHash = sha256Hex(id + "|" + entry.tenantId() + "|" + entry.eventType() + "|" + traceId);
        jdbcTemplate.update(
                INSERT_SQL,
                id,
                entry.tenantId(),
                entry.actorId(),
                entry.eventType(),
                entry.outcome(),
                traceId,
                detailJson,
                GENESIS_HASH,
                rowHash,
                Timestamp.from(Instant.now())
        );
    }

    private String serializeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize stand-in audit detail", ex);
        }
    }

    private static String sha256Hex(String input) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }
}
