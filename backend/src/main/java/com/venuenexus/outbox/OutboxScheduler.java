package com.venuenexus.outbox;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Triggers {@link OutboxRelay} on the configured fixed interval (default 1000 ms).
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(prefix = "nexus.events", name = "relay-enabled", havingValue = "true", matchIfMissing = true)
public class OutboxScheduler {

    private final OutboxRelay outboxRelay;

    public OutboxScheduler(OutboxRelay outboxRelay) {
        this.outboxRelay = outboxRelay;
    }

    @Scheduled(fixedDelayString = "${nexus.events.relay-interval-ms:1000}")
    public void pollAndRelay() {
        outboxRelay.relayBatch();
    }
}

