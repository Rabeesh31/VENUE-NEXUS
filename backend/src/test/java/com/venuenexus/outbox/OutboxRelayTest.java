package com.venuenexus.outbox;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.venuenexus.config.NexusProperties;
import com.venuenexus.platform.metrics.NexusMetrics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class OutboxRelayTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    @DisplayName("Publishes valid outbox event, preserves tenant/correlation metadata, and marks PUBLISHED only after ack")
    void publishesValidEventAndMarksPublishedAfterAck() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-07T14:00:00Z"));
        InMemoryOutboxStore store = new InMemoryOutboxStore();
        UUID tenantId = UUID.randomUUID();
        UUID locationId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();

        String envelope = validEnvelopeJson(eventId, "session.pending", tenantId, locationId, sessionId, "trace-12345678");
        store.insertPending(eventId, tenantId, locationId, "session.pending", "CUSTOMER_SESSION", sessionId.toString(), envelope, clock.instant());

        List<String> publishedTopics = new ArrayList<>();
        List<String> publishedKeys = new ArrayList<>();
        OutboxMessagePublisher publisher = (topic, key, rec) -> {
            publishedTopics.add(topic);
            publishedKeys.add(key);
        };

        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        NexusMetrics metrics = new NexusMetrics(registry);
        OutboxRelay relay = new OutboxRelay(store, publisher, null, objectMapper, new NexusProperties(), metrics, clock);

        int published = relay.relayBatch();

        assertThat(published).isEqualTo(1);
        assertThat(publishedTopics).containsExactly("venue-nexus.sessions.v1");
        assertThat(publishedKeys).containsExactly(tenantId + ":" + sessionId);
        OutboxRecord stored = store.get(eventId);
        assertThat(stored.status()).isEqualTo("PUBLISHED");
        assertThat(stored.publishedAt()).isNotNull();
        assertThat(registry.get("outbox_published_total").counter().count()).isEqualTo(1.0);
    }

    @Test
    @DisplayName("Outage then recovery: broker failure triggers exponential backoff retries and eventually publishes")
    void brokerOutageThenRecoveryWithBackoff() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-07T14:00:00Z"));
        InMemoryOutboxStore store = new InMemoryOutboxStore();
        UUID tenantId = UUID.randomUUID();
        UUID locationId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();

        String envelope = validEnvelopeJson(eventId, "order.placed", tenantId, locationId, orderId, "trace-order-1");
        store.insertPending(eventId, tenantId, locationId, "order.placed", "CUSTOMER_ORDER", orderId.toString(), envelope, clock.instant());

        AtomicBoolean brokerDown = new AtomicBoolean(true);
        AtomicInteger publishAttempts = new AtomicInteger(0);
        OutboxMessagePublisher publisher = (topic, key, rec) -> {
            publishAttempts.incrementAndGet();
            if (brokerDown.get()) {
                throw new IllegalStateException("Redpanda unavailable");
            }
        };

        NexusProperties props = new NexusProperties();
        props.getEvents().setInitialBackoffSeconds(2);
        props.getEvents().setMaxBackoffSeconds(60);
        props.getEvents().setMaxAttempts(5);

        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        OutboxRelay relay = new OutboxRelay(store, publisher, null, objectMapper, props, new NexusMetrics(registry), clock);

        // Attempt 1 fails -> attempts=1, status stays PENDING
        assertThat(relay.relayBatch()).isEqualTo(0);
        assertThat(store.get(eventId).attempts()).isEqualTo(1);
        assertThat(store.get(eventId).status()).isEqualTo("PENDING");

        // Immediately retrying (0s elapsed < 2s backoff) does NOT hit broker
        assertThat(relay.relayBatch()).isEqualTo(0);
        assertThat(publishAttempts.get()).isEqualTo(1);

        // Advance clock by 2s and recover broker -> publishes cleanly to orders topic
        clock.advance(Duration.ofSeconds(2));
        brokerDown.set(false);
        assertThat(relay.relayBatch()).isEqualTo(1);
        assertThat(store.get(eventId).status()).isEqualTo("PUBLISHED");
        assertThat(registry.get("outbox_retry_total").counter().count()).isEqualTo(1.0);
    }

    @Test
    @DisplayName("Exhausting max attempts marks outbox row FAILED")
    void marksFailedAfterBoundedAttempts() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-07T14:00:00Z"));
        InMemoryOutboxStore store = new InMemoryOutboxStore();
        UUID tenantId = UUID.randomUUID();
        UUID locationId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();

        String envelope = validEnvelopeJson(eventId, "session.activated", tenantId, locationId, sessionId, "trace-fail-1");
        store.insertPending(eventId, tenantId, locationId, "session.activated", "CUSTOMER_SESSION", sessionId.toString(), envelope, clock.instant());

        OutboxMessagePublisher failingPublisher = (t, k, r) -> {
            throw new IllegalStateException("Persistent broker failure");
        };
        NexusProperties props = new NexusProperties();
        props.getEvents().setMaxAttempts(3);
        props.getEvents().setInitialBackoffSeconds(1);

        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        OutboxRelay relay = new OutboxRelay(store, failingPublisher, null, objectMapper, props, new NexusMetrics(registry), clock);

        relay.relayBatch();
        clock.advance(Duration.ofSeconds(2));
        relay.relayBatch();
        clock.advance(Duration.ofSeconds(4));
        relay.relayBatch();

        assertThat(store.get(eventId).status()).isEqualTo("FAILED");
        assertThat(store.get(eventId).attempts()).isEqualTo(3);
        assertThat(registry.get("outbox_failed_total").counter().count()).isEqualTo(1.0);
    }

    @Test
    @DisplayName("Malformed poison-pill event moves to DEAD_LETTER without blocking healthy events in batch")
    void malformedPayloadDoesNotBlockHealthyEvents() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-07T14:00:00Z"));
        InMemoryOutboxStore store = new InMemoryOutboxStore();
        UUID tenantId = UUID.randomUUID();
        UUID locationId = UUID.randomUUID();

        UUID badId = UUID.randomUUID();
        store.insertPending(badId, tenantId, locationId, "session.pending", "CUSTOMER_SESSION", badId.toString(), "{not-valid-json", clock.instant());

        UUID goodId = UUID.randomUUID();
        String goodEnvelope = validEnvelopeJson(goodId, "session.pending", tenantId, locationId, goodId, "trace-good-1");
        store.insertPending(goodId, tenantId, locationId, "session.pending", "CUSTOMER_SESSION", goodId.toString(), goodEnvelope, clock.instant().plusMillis(10));

        List<UUID> publishedIds = new ArrayList<>();
        OutboxMessagePublisher publisher = (t, k, r) -> publishedIds.add(r.id());

        OutboxRelay relay = new OutboxRelay(store, publisher, null, objectMapper, new NexusProperties(), new NexusMetrics(new SimpleMeterRegistry()), clock);

        int published = relay.relayBatch();

        assertThat(published).isEqualTo(1);
        assertThat(publishedIds).containsExactly(goodId);
        assertThat(store.get(badId).status()).isEqualTo("DEAD_LETTER");
        assertThat(store.get(goodId).status()).isEqualTo("PUBLISHED");
    }

    @Test
    @DisplayName("Two concurrent relays with SKIP LOCKED semantics never publish the same row twice")
    void twoRelaysConcurrentlyDoNotDoublePublish() throws Exception {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-07T14:00:00Z"));
        InMemoryOutboxStore store = new InMemoryOutboxStore();
        UUID tenantId = UUID.randomUUID();
        UUID locationId = UUID.randomUUID();

        int totalEvents = 50;
        for (int i = 0; i < totalEvents; i++) {
            UUID id = UUID.randomUUID();
            String env = validEnvelopeJson(id, "session.pending", tenantId, locationId, id, "trace-" + i);
            store.insertPending(id, tenantId, locationId, "session.pending", "CUSTOMER_SESSION", id.toString(), env, clock.instant().plusMillis(i));
        }

        ConcurrentMap<UUID, AtomicInteger> publishCounts = new ConcurrentHashMap<>();
        OutboxMessagePublisher publisher = (t, k, r) ->
                publishCounts.computeIfAbsent(r.id(), ignored -> new AtomicInteger(0)).incrementAndGet();

        OutboxRelay relay1 = new OutboxRelay(store, publisher, null, objectMapper, new NexusProperties(), new NexusMetrics(new SimpleMeterRegistry()), clock);
        OutboxRelay relay2 = new OutboxRelay(store, publisher, null, objectMapper, new NexusProperties(), new NexusMetrics(new SimpleMeterRegistry()), clock);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        Future<Integer> f1 = pool.submit(relay1::relayBatch);
        Future<Integer> f2 = pool.submit(relay2::relayBatch);
        int totalPublished = f1.get(5, TimeUnit.SECONDS) + f2.get(5, TimeUnit.SECONDS);
        pool.shutdown();

        assertThat(totalPublished).isEqualTo(totalEvents);
        assertThat(publishCounts).hasSize(totalEvents);
        assertThat(publishCounts.values()).allSatisfy(count -> assertThat(count.get()).isEqualTo(1));
    }

    private String validEnvelopeJson(UUID eventId, String eventType, UUID tenantId, UUID locationId, UUID aggregateId, String traceId) {
        return """
                {
                  "eventId": "%s",
                  "eventType": "%s",
                  "eventVersion": 1,
                  "occurredAt": "2026-12-07T14:00:00.000Z",
                  "tenantId": "%s",
                  "locationId": "%s",
                  "traceId": "%s",
                  "actor": {"type": "CUSTOMER", "id": "%s"},
                  "payload": {"sessionId": "%s", "venueId": "%s"}
                }
                """.formatted(eventId, eventType, tenantId, locationId, traceId, aggregateId, aggregateId, locationId);
    }

    static final class MutableClock extends Clock {
        private Instant instant;

        MutableClock(Instant instant) {
            this.instant = instant;
        }

        void advance(Duration delta) {
            this.instant = this.instant.plus(delta);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }

    static final class InMemoryOutboxStore implements OutboxStore {
        private final Map<UUID, OutboxRecord> rows = new ConcurrentHashMap<>();
        private final Set<UUID> locked = ConcurrentHashMap.newKeySet();

        void insertPending(UUID id, UUID tenantId, UUID locationId, String eventType, String aggregateType,
                           String aggregateId, String payload, Instant createdAt) {
            rows.put(id, new OutboxRecord(id, tenantId, locationId, eventType, aggregateType, aggregateId,
                    payload, "PENDING", 0, null, null, createdAt.atOffset(ZoneOffset.UTC)));
        }

        OutboxRecord get(UUID id) {
            return rows.get(id);
        }

        @Override
        public synchronized List<OutboxRecord> lockNextEligibleBatch(int limit, Duration initialBackoff, Duration maxBackoff, Instant now) {
            List<OutboxRecord> eligible = rows.values().stream()
                    .filter(r -> "PENDING".equals(r.status()))
                    .filter(r -> !locked.contains(r.id()))
                    .filter(r -> isBackoffElapsed(r, initialBackoff, maxBackoff, now))
                    .sorted(Comparator.comparing(OutboxRecord::createdAt))
                    .toList();
            List<OutboxRecord> acquired = new ArrayList<>();
            for (OutboxRecord candidate : eligible) {
                if (acquired.size() >= limit) {
                    break;
                }
                if (locked.add(candidate.id())) {
                    acquired.add(candidate);
                }
            }
            return acquired;
        }

        private boolean isBackoffElapsed(OutboxRecord r, Duration initial, Duration max, Instant now) {
            if (r.lastAttemptAt() == null) {
                return true;
            }
            long multiplier = 1L << Math.min(20, Math.max(0, r.attempts() - 1));
            long delaySecs = Math.min(max.toSeconds(), initial.toSeconds() * multiplier);
            return !r.lastAttemptAt().toInstant().plusSeconds(delaySecs).isAfter(now);
        }

        @Override
        public synchronized long countPending() {
            return rows.values().stream().filter(r -> "PENDING".equals(r.status())).count();
        }

        @Override
        public synchronized void markPublished(UUID id, Instant attemptedAt, Instant publishedAt) {
            rows.computeIfPresent(id, (k, v) -> new OutboxRecord(v.id(), v.tenantId(), v.locationId(), v.eventType(),
                    v.aggregateType(), v.aggregateId(), v.payload(), "PUBLISHED", v.attempts(),
                    attemptedAt.atOffset(ZoneOffset.UTC), publishedAt.atOffset(ZoneOffset.UTC), v.createdAt()));
            locked.remove(id);
        }

        @Override
        public synchronized void markRetry(UUID id, int newAttempts, Instant attemptedAt) {
            rows.computeIfPresent(id, (k, v) -> new OutboxRecord(v.id(), v.tenantId(), v.locationId(), v.eventType(),
                    v.aggregateType(), v.aggregateId(), v.payload(), "PENDING", newAttempts,
                    attemptedAt.atOffset(ZoneOffset.UTC), v.publishedAt(), v.createdAt()));
            locked.remove(id);
        }

        @Override
        public synchronized void markFailed(UUID id, int newAttempts, Instant attemptedAt) {
            rows.computeIfPresent(id, (k, v) -> new OutboxRecord(v.id(), v.tenantId(), v.locationId(), v.eventType(),
                    v.aggregateType(), v.aggregateId(), v.payload(), "FAILED", newAttempts,
                    attemptedAt.atOffset(ZoneOffset.UTC), v.publishedAt(), v.createdAt()));
            locked.remove(id);
        }

        @Override
        public synchronized void markDeadLetter(UUID id, int newAttempts, Instant attemptedAt) {
            rows.computeIfPresent(id, (k, v) -> new OutboxRecord(v.id(), v.tenantId(), v.locationId(), v.eventType(),
                    v.aggregateType(), v.aggregateId(), v.payload(), "DEAD_LETTER", newAttempts,
                    attemptedAt.atOffset(ZoneOffset.UTC), v.publishedAt(), v.createdAt()));
            locked.remove(id);
        }
    }
}
