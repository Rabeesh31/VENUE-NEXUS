package com.venuenexus.outbox;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

/**
 * Publishes outbox records to Redpanda/Kafka and waits synchronously for broker acknowledgement
 * inside the background relay transaction.
 */
@Component
@ConditionalOnProperty(prefix = "nexus.events", name = "kafka-enabled", havingValue = "true")
@ConditionalOnBean(KafkaTemplate.class)
public class KafkaOutboxMessagePublisher implements OutboxMessagePublisher {

    private static final long ACK_TIMEOUT_SECONDS = 5L;

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;

    public KafkaOutboxMessagePublisher(KafkaTemplate<String, String> kafkaTemplate, ObjectMapper objectMapper) {
        this.kafkaTemplate = Objects.requireNonNull(kafkaTemplate, "kafkaTemplate must not be null");
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper must not be null");
    }

    @Override
    public void publish(String topic, String partitionKey, OutboxRecord record) {
        String traceId = extractTraceId(record.payload());
        ProducerRecord<String, String> producerRecord = new ProducerRecord<>(topic, partitionKey, record.payload());
        addHeader(producerRecord, "X-Event-Id", record.id() != null ? record.id().toString() : null);
        addHeader(producerRecord, "X-Event-Type", record.eventType());
        addHeader(producerRecord, "X-Tenant-Id", record.tenantId() != null ? record.tenantId().toString() : "platform");
        addHeader(producerRecord, "X-Aggregate-Id", record.aggregateId());
        addHeader(producerRecord, "X-Trace-Id", traceId);

        try {
            kafkaTemplate.send(producerRecord).get(ACK_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for broker acknowledgement", ex);
        } catch (Exception ex) {
            throw new IllegalStateException("Broker publish failed for outbox event " + record.id(), ex);
        }
    }

    private String extractTraceId(String payload) {
        try {
            JsonNode root = objectMapper.readTree(payload);
            JsonNode traceNode = root.get("traceId");
            return traceNode != null && !traceNode.isNull() ? traceNode.asText() : null;
        } catch (Exception ex) {
            return null;
        }
    }

    private void addHeader(ProducerRecord<String, String> producerRecord, String name, String value) {
        if (value != null && !value.isBlank()) {
            producerRecord.headers().add(name, value.getBytes(StandardCharsets.UTF_8));
        }
    }
}

