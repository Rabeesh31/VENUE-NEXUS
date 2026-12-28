package com.venuenexus.outbox;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Persistence port for {@code outbox_event} row locking and status updates.
 */
public interface OutboxStore {

    List<OutboxRecord> lockNextEligibleBatch(int limit, Duration initialBackoff, Duration maxBackoff, Instant now);

    long countPending();

    void markPublished(UUID id, Instant attemptedAt, Instant publishedAt);

    void markRetry(UUID id, int newAttempts, Instant attemptedAt);

    void markFailed(UUID id, int newAttempts, Instant attemptedAt);

    void markDeadLetter(UUID id, int newAttempts, Instant attemptedAt);
}

