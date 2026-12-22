package com.venuenexus.outbox;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.venuenexus.platform.metrics.NexusMetrics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

class StaffBadgeProjectionTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    @DisplayName("Tracks pending count per tenant+venue, deduplicates duplicate eventId, and handles activation/ended")
    void tracksBadgeCountsWithDedupeAndTenantIsolation() {
        InMemoryCounterStore store = new InMemoryCounterStore();
        StaffBadgeProjection projection = new StaffBadgeProjection(store, objectMapper, new NexusMetrics(new SimpleMeterRegistry()), Clock.systemUTC());

        UUID tenantA = UUID.randomUUID();
        UUID tenantB = UUID.randomUUID();
        UUID venueA = UUID.randomUUID();
        UUID venueB = UUID.randomUUID();
        UUID session1 = UUID.randomUUID();
        UUID session2 = UUID.randomUUID();
        UUID pendingEvent1 = UUID.randomUUID();

        String pendingJson = sessionEventJson(pendingEvent1, "session.pending", tenantA, venueA, session1, null);
        assertThat(projection.handleEventJson(pendingJson)).isTrue();
        assertThat(projection.handleEventJson(pendingJson)).isTrue(); // duplicate eventId
        assertThat(projection.getPendingCount(tenantA, venueA)).isEqualTo(1L);
        assertThat(projection.getPendingCount(tenantB, venueB)).isEqualTo(0L);

        // Tenant B session pending
        assertThat(projection.handleEventJson(sessionEventJson(UUID.randomUUID(), "session.pending", tenantB, venueB, session2, null))).isTrue();
        assertThat(projection.getPendingCount(tenantA, venueA)).isEqualTo(1L);
        assertThat(projection.getPendingCount(tenantB, venueB)).isEqualTo(1L);

        // Activate session1 -> decrements Tenant A only
        assertThat(projection.handleEventJson(sessionEventJson(UUID.randomUUID(), "session.activated", tenantA, venueA, session1, "PENDING_STAFF_CONFIRMATION"))).isTrue();
        assertThat(projection.getPendingCount(tenantA, venueA)).isEqualTo(0L);
        assertThat(projection.getPendingCount(tenantB, venueB)).isEqualTo(1L);

        // Ending an already ACTIVE session does NOT decrement pending counter or go negative
        assertThat(projection.handleEventJson(sessionEventJson(UUID.randomUUID(), "session.ended", tenantA, venueA, session1, "ACTIVE"))).isTrue();
        assertThat(projection.getPendingCount(tenantA, venueA)).isEqualTo(0L);
    }

    @Test
    @DisplayName("Out-of-order activated event before pending event never yields negative count or phantom badge")
    void outOfOrderEventsHandledSafely() {
        InMemoryCounterStore store = new InMemoryCounterStore();
        StaffBadgeProjection projection = new StaffBadgeProjection(store, objectMapper, new NexusMetrics(new SimpleMeterRegistry()), Clock.systemUTC());

        UUID tenant = UUID.randomUUID();
        UUID venue = UUID.randomUUID();
        UUID session = UUID.randomUUID();

        // Activated arrives first -> counter stays 0, session marked CLEARED
        projection.handleEventJson(sessionEventJson(UUID.randomUUID(), "session.activated", tenant, venue, session, "PENDING_STAFF_CONFIRMATION"));
        assertThat(projection.getPendingCount(tenant, venue)).isEqualTo(0L);

        // Delayed pending arrives later -> ignored because session already CLEARED
        projection.handleEventJson(sessionEventJson(UUID.randomUUID(), "session.pending", tenant, venue, session, null));
        assertThat(projection.getPendingCount(tenant, venue)).isEqualTo(0L);
    }

    @Test
    @DisplayName("Malformed payload returns false safely without throwing")
    void malformedEventIgnoredSafely() {
        InMemoryCounterStore store = new InMemoryCounterStore();
        StaffBadgeProjection projection = new StaffBadgeProjection(store, objectMapper, new NexusMetrics(new SimpleMeterRegistry()), Clock.systemUTC());

        assertThat(projection.handleEventJson("{broken")).isFalse();
        assertThat(projection.handleEventJson("{\"eventType\":\"session.pending\"}")).isFalse();
    }

    private String sessionEventJson(UUID eventId, String eventType, UUID tenantId, UUID venueId, UUID sessionId, String previousState) {
        String prevPart = previousState == null ? "" : ", \"previousState\": \"" + previousState + "\"";
        return """
                {
                  "eventId": "%s",
                  "eventType": "%s",
                  "eventVersion": 1,
                  "occurredAt": "2026-12-07T14:10:00Z",
                  "tenantId": "%s",
                  "locationId": "%s",
                  "traceId": "trace-badge-1",
                  "actor": {"type": "STAFF", "id": "%s"},
                  "payload": {"sessionId": "%s", "venueId": "%s"%s}
                }
                """.formatted(eventId, eventType, tenantId, venueId, sessionId, sessionId, venueId, prevPart);
    }

    static final class InMemoryCounterStore implements StaffBadgeCounterStore {
        private final Set<UUID> seenEvents = ConcurrentHashMap.newKeySet();
        private final Map<String, String> sessionStates = new ConcurrentHashMap<>();
        private final Map<String, AtomicLong> counters = new ConcurrentHashMap<>();

        @Override
        public void recordPending(UUID eventId, UUID tenantId, UUID venueId, UUID sessionId) {
            if (!seenEvents.add(eventId)) {
                return;
            }
            String stateKey = tenantId + ":" + sessionId;
            String prev = sessionStates.putIfAbsent(stateKey, "PENDING");
            if (prev == null) {
                counters.computeIfAbsent(tenantId + ":" + venueId, k -> new AtomicLong(0)).incrementAndGet();
            }
        }

        @Override
        public void recordClearedFromPending(UUID eventId, UUID tenantId, UUID venueId, UUID sessionId, boolean decrementIfPending) {
            if (!seenEvents.add(eventId)) {
                return;
            }
            String prev = sessionStates.put(tenantId + ":" + sessionId, "CLEARED");
            if (decrementIfPending && !"CLEARED".equals(prev)) {
                counters.computeIfAbsent(tenantId + ":" + venueId, k -> new AtomicLong(0))
                        .updateAndGet(v -> Math.max(0L, v - 1L));
            }
        }

        @Override
        public long getPendingCount(UUID tenantId, UUID venueId) {
            AtomicLong counter = counters.get(tenantId + ":" + venueId);
            return counter == null ? 0L : counter.get();
        }
    }
}

