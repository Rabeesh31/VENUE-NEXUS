package com.venuenexus.outbox;

/**
 * Port for publishing outbox events to the configured broker (Redpanda/Kafka).
 * Implementations must block only inside the background relay until broker acknowledgement.
 */
public interface OutboxMessagePublisher {

    void publish(String topic, String partitionKey, OutboxRecord record);
}

