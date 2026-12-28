package com.venuenexus.outbox;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.venuenexus.config.NexusProperties;
import com.venuenexus.platform.metrics.NexusMetrics;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Transactional Outbox relay publishing persisted {@code outbox_event} rows to Redpanda/Kafka
 * in bounded batches using {@code SELECT ... FOR UPDATE SKIP LOCKED}, exponential backoff,
 * and poison-pill isolation ({@code DEAD_LETTER} on malformed payload).
 */
@Component
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final OutboxStore outboxStore;
    private final OutboxMessagePublisher publisher;
    private final TransactionTemplate transactionTemplate;
    private final ObjectMapper objectMapper;
    private final NexusProperties properties;
    private final NexusMetrics metrics;
    private final Clock clock;

    @Autowired
    public OutboxRelay(
            Optional<OutboxStore> outboxStore,
            Optional<OutboxMessagePublisher> publisher,
            Optional<PlatformTransactionManager> transactionManager,
            ObjectMapper objectMapper,
            NexusProperties properties,
            NexusMetrics metrics,
            Optional<Clock> clock) {
        this(
                outboxStore.orElse(null),
                publisher.orElse(null),
                transactionManager.map(TransactionTemplate::new).orElse(null),
                objectMapper,
                properties,
                metrics,
                clock.orElseGet(Clock::systemUTC)
        );
    }

    public OutboxRelay(
            OutboxStore outboxStore,
            OutboxMessagePublisher publisher,
            TransactionTemplate transactionTemplate,
            ObjectMapper objectMapper,
            NexusProperties properties,
            NexusMetrics metrics,
            Clock clock) {
        this.outboxStore = outboxStore;
        this.publisher = publisher;
        this.transactionTemplate = transactionTemplate;
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper must not be null");
        this.properties = Objects.requireNonNull(properties, "properties must not be null");
        this.metrics = Objects.requireNonNull(metrics, "metrics must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    public int relayBatch() {
        if (outboxStore == null || publisher == null) {
            return 0;
        }
        int processed = executeInTransaction(this::processLockedBatch);
        refreshPendingGauge();
        return processed;
    }

    private int processLockedBatch() {
        NexusProperties.EventsProperties eventsProps = properties.getEvents();
        Instant now = Instant.now(clock);
        List<OutboxRecord> batch = outboxStore.lockNextEligibleBatch(
                eventsProps.getRelayBatchSize(),
                Duration.ofSeconds(eventsProps.getInitialBackoffSeconds()),
                Duration.ofSeconds(eventsProps.getMaxBackoffSeconds()),
                now
        );
        int publishedCount = 0;
        for (OutboxRecord record : batch) {
            if (dispatchSingle(record, eventsProps.getMaxAttempts())) {
                publishedCount++;
            }
        }
        return publishedCount;
    }

    private boolean dispatchSingle(OutboxRecord record, int maxAttempts) {
        Instant startedAt = Instant.now(clock);
        String eventType = safeEventType(record);
        try {
            validateEnvelope(record);
            String topic = resolveTopic(eventType);
            String partitionKey = resolvePartitionKey(record);

            publisher.publish(topic, partitionKey, record);

            Instant finishedAt = Instant.now(clock);
            outboxStore.markPublished(record.id(), startedAt, finishedAt);
            metrics.recordOutboxPublished(eventType);
            metrics.recordOutboxPublishLatency(Duration.between(startedAt, finishedAt), eventType);
            return true;
        } catch (OutboxSerializationException ex) {
            int nextAttempts = record.attempts() + 1;
            outboxStore.markDeadLetter(record.id(), nextAttempts, startedAt);
            metrics.recordOutboxFailed(eventType);
            log.warn("Moved malformed outbox event to DEAD_LETTER [id={}, eventType={}, reason={}]",
                    record.id(), eventType, ex.getMessage());
            return false;
        } catch (RuntimeException ex) {
            int nextAttempts = record.attempts() + 1;
            if (nextAttempts >= maxAttempts) {
                outboxStore.markFailed(record.id(), nextAttempts, startedAt);
                metrics.recordOutboxFailed(eventType);
                log.error("Outbox event exhausted {} attempts and was marked FAILED [id={}, eventType={}]",
                        maxAttempts, record.id(), eventType, ex);
            } else {
                outboxStore.markRetry(record.id(), nextAttempts, startedAt);
                metrics.recordOutboxRetry(eventType);
                log.warn("Outbox event publish failed; scheduled retry [id={}, eventType={}, attempts={}]",
                        record.id(), eventType, nextAttempts);
            }
            return false;
        }
    }

    void validateEnvelope(OutboxRecord record) {
        if (record == null || record.payload() == null || record.payload().isBlank()) {
            throw new OutboxSerializationException("Outbox payload is blank");
        }
        try {
            JsonNode root = objectMapper.readTree(record.payload());
            if (!root.isObject()) {
                throw new OutboxSerializationException("Outbox payload must be a JSON object");
            }
            if (!root.hasNonNull("eventId") || !root.hasNonNull("eventType") || !root.has("payload")) {
                throw new OutboxSerializationException("Outbox payload missing required envelope fields");
            }
        } catch (OutboxSerializationException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new OutboxSerializationException("Invalid JSON in outbox payload", ex);
        }
    }

    String resolveTopic(String eventType) {
        if (eventType != null && eventType.startsWith("order.")) {
            return properties.getEvents().getOrdersTopic();
        }
        return properties.getEvents().getSessionsTopic();
    }

    String resolvePartitionKey(OutboxRecord record) {
        String tenantPart = record.tenantId() != null ? record.tenantId().toString() : "platform";
        String aggregatePart = record.aggregateId() != null ? record.aggregateId() : "unknown";
        return tenantPart + ":" + aggregatePart;
    }

    private String safeEventType(OutboxRecord record) {
        return (record != null && record.eventType() != null && !record.eventType().isBlank())
                ? record.eventType()
                : "unknown";
    }

    private void refreshPendingGauge() {
        try {
            metrics.setOutboxPendingCount(outboxStore.countPending());
        } catch (RuntimeException ex) {
            log.debug("Failed to refresh outbox pending count gauge", ex);
        }
    }

    private int executeInTransaction(java.util.function.IntSupplier action) {
        if (transactionTemplate == null) {
            return action.getAsInt();
        }
        Integer result = transactionTemplate.execute(status -> action.getAsInt());
        return result != null ? result : 0;
    }
}

