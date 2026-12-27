package com.venuenexus.outbox;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.venuenexus.platform.metrics.NexusMetrics;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Idempotent event projection maintaining the pending-confirmation badge counter per tenant and venue
 * from {@code session.pending}, {@code session.activated}, and {@code session.ended} events.
 */
@Component
public class StaffBadgeProjection {

    private static final Logger log = LoggerFactory.getLogger(StaffBadgeProjection.class);
    private static final String STATE_PENDING_CONFIRMATION = "PENDING_STAFF_CONFIRMATION";

    private final StaffBadgeCounterStore counterStore;
    private final ObjectMapper objectMapper;
    private final NexusMetrics metrics;
    private final Clock clock;

    @Autowired
    public StaffBadgeProjection(
            Optional<StaffBadgeCounterStore> counterStore,
            ObjectMapper objectMapper,
            NexusMetrics metrics,
            Optional<Clock> clock) {
        this(
                counterStore.orElse(null),
                objectMapper,
                metrics,
                clock.orElseGet(Clock::systemUTC)
        );
    }

    public StaffBadgeProjection(
            StaffBadgeCounterStore counterStore,
            ObjectMapper objectMapper,
            NexusMetrics metrics,
            Clock clock) {
        this.counterStore = counterStore;
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper must not be null");
        this.metrics = Objects.requireNonNull(metrics, "metrics must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    @KafkaListener(
            topics = "${nexus.events.sessions-topic:venue-nexus.sessions.v1}",
            groupId = "venue-nexus-staff-badge",
            autoStartup = "${nexus.events.kafka-enabled:false}"
    )
    public void onSessionEvent(String eventJson) {
        handleEventJson(eventJson);
    }

    public boolean handleEventJson(String eventJson) {
        if (counterStore == null || eventJson == null || eventJson.isBlank()) {
            return false;
        }
        Instant start = Instant.now(clock);
        String eventType = "unknown";
        try {
            JsonNode root = objectMapper.readTree(eventJson);
            if (!root.isObject()) {
                log.warn("Ignoring non-object session event payload in StaffBadgeProjection");
                return false;
            }
            UUID eventId = parseUuid(root.get("eventId"));
            eventType = textOrNull(root.get("eventType"));
            UUID tenantId = parseUuid(root.get("tenantId"));
            JsonNode payload = root.get("payload");
            if (eventId == null || eventType == null || tenantId == null || payload == null || !payload.isObject()) {
                log.warn("Ignoring session event missing envelope fields [eventType={}]", eventType);
                return false;
            }
            UUID venueId = parseUuid(payload.get("venueId"));
            if (venueId == null) {
                venueId = parseUuid(root.get("locationId"));
            }
            UUID sessionId = parseUuid(payload.get("sessionId"));
            if (venueId == null || sessionId == null) {
                log.warn("Ignoring session event missing venueId/sessionId [eventId={}, eventType={}]", eventId, eventType);
                return false;
            }

            switch (eventType) {
                case "session.pending" -> counterStore.recordPending(eventId, tenantId, venueId, sessionId);
                case "session.activated" -> counterStore.recordClearedFromPending(eventId, tenantId, venueId, sessionId, true);
                case "session.ended" -> {
                    String previousState = textOrNull(payload.get("previousState"));
                    boolean wasPending = STATE_PENDING_CONFIRMATION.equalsIgnoreCase(previousState);
                    counterStore.recordClearedFromPending(eventId, tenantId, venueId, sessionId, wasPending);
                }
                default -> {
                    log.debug("Ignoring unrelated eventType in StaffBadgeProjection [eventType={}]", eventType);
                    return false;
                }
            }
            metrics.recordEventProcessingLatency(Duration.between(start, Instant.now(clock)), eventType);
            return true;
        } catch (Exception ex) {
            log.warn("Failed to process session event in StaffBadgeProjection [eventType={}]: {}", eventType, ex.getMessage());
            return false;
        }
    }

    public long getPendingCount(UUID tenantId, UUID venueId) {
        if (counterStore == null) {
            return 0L;
        }
        return counterStore.getPendingCount(tenantId, venueId);
    }

    private static UUID parseUuid(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        String text = node.asText();
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(text.trim());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static String textOrNull(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        String text = node.asText();
        return text == null || text.isBlank() ? null : text.trim();
    }
}

