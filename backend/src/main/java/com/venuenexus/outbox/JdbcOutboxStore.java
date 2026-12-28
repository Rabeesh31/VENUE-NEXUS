package com.venuenexus.outbox;

import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * PostgreSQL {@code outbox_event} store using {@code SELECT ... FOR UPDATE SKIP LOCKED}
 * and exponential backoff derived from V4's {@code attempts} and {@code last_attempt_at} columns.
 */
@Component
@ConditionalOnBean(JdbcTemplate.class)
public class JdbcOutboxStore implements OutboxStore {

    private static final String LOCK_BATCH_SQL = """
            SELECT id, tenant_id, location_id, event_type, aggregate_type, aggregate_id,
                   payload::text AS payload, status, attempts, last_attempt_at, published_at, created_at
            FROM outbox_event
            WHERE status = 'PENDING'
              AND (
                last_attempt_at IS NULL
                OR last_attempt_at <= (? - make_interval(secs => LEAST(?, ? * POWER(2, GREATEST(attempts - 1, 0)))))
              )
            ORDER BY created_at ASC
            LIMIT ?
            FOR UPDATE SKIP LOCKED
            """;

    private static final RowMapper<OutboxRecord> ROW_MAPPER = (rs, rowNum) -> new OutboxRecord(
            rs.getObject("id", UUID.class),
            rs.getObject("tenant_id", UUID.class),
            rs.getObject("location_id", UUID.class),
            rs.getString("event_type"),
            rs.getString("aggregate_type"),
            rs.getString("aggregate_id"),
            rs.getString("payload"),
            rs.getString("status"),
            rs.getInt("attempts"),
            toOffsetDateTime(rs.getTimestamp("last_attempt_at")),
            toOffsetDateTime(rs.getTimestamp("published_at")),
            toOffsetDateTime(rs.getTimestamp("created_at"))
    );

    private final JdbcTemplate jdbcTemplate;

    public JdbcOutboxStore(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate, "jdbcTemplate must not be null");
    }

    @Override
    public List<OutboxRecord> lockNextEligibleBatch(int limit, Duration initialBackoff, Duration maxBackoff, Instant now) {
        double initialSecs = Math.max(1.0d, initialBackoff.toMillis() / 1000.0d);
        double maxSecs = Math.max(initialSecs, maxBackoff.toMillis() / 1000.0d);
        return jdbcTemplate.query(
                LOCK_BATCH_SQL,
                ROW_MAPPER,
                Timestamp.from(now),
                maxSecs,
                initialSecs,
                limit
        );
    }

    @Override
    public long countPending() {
        Long count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM outbox_event WHERE status = 'PENDING'", Long.class);
        return count != null ? count : 0L;
    }

    @Override
    public void markPublished(UUID id, Instant attemptedAt, Instant publishedAt) {
        jdbcTemplate.update(
                "UPDATE outbox_event SET status = 'PUBLISHED', last_attempt_at = ?, published_at = ? WHERE id = ?",
                Timestamp.from(attemptedAt),
                Timestamp.from(publishedAt),
                id
        );
    }

    @Override
    public void markRetry(UUID id, int newAttempts, Instant attemptedAt) {
        jdbcTemplate.update(
                "UPDATE outbox_event SET attempts = ?, last_attempt_at = ? WHERE id = ?",
                newAttempts,
                Timestamp.from(attemptedAt),
                id
        );
    }

    @Override
    public void markFailed(UUID id, int newAttempts, Instant attemptedAt) {
        jdbcTemplate.update(
                "UPDATE outbox_event SET status = 'FAILED', attempts = ?, last_attempt_at = ? WHERE id = ?",
                newAttempts,
                Timestamp.from(attemptedAt),
                id
        );
    }

    @Override
    public void markDeadLetter(UUID id, int newAttempts, Instant attemptedAt) {
        jdbcTemplate.update(
                "UPDATE outbox_event SET status = 'DEAD_LETTER', attempts = ?, last_attempt_at = ? WHERE id = ?",
                newAttempts,
                Timestamp.from(attemptedAt),
                id
        );
    }

    private static OffsetDateTime toOffsetDateTime(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant().atOffset(ZoneOffset.UTC);
    }
}

