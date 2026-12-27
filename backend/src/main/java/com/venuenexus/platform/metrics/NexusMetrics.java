package com.venuenexus.platform.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Shared Micrometer metrics for Sprint 2 OTP, session, order, outbox, and infrastructure health.
 * Uses strictly low-cardinality tags — never mobile numbers, OTPs, tokens, session IDs, or user IDs.
 */
@Component
public class NexusMetrics {

    private final MeterRegistry meterRegistry;
    private final AtomicLong outboxPendingCount = new AtomicLong(0);
    private final AtomicInteger redisHealthy = new AtomicInteger(1);
    private final AtomicInteger objectStoreHealthy = new AtomicInteger(1);

    @Autowired
    public NexusMetrics(Optional<MeterRegistry> meterRegistry) {
        this.meterRegistry = meterRegistry.orElseGet(SimpleMeterRegistry::new);
        registerGauges();
    }

    public NexusMetrics(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry != null ? meterRegistry : new SimpleMeterRegistry();
        registerGauges();
    }

    private void registerGauges() {
        Gauge.builder("outbox_pending_count", outboxPendingCount, AtomicLong::get)
                .description("Current number of pending outbox events awaiting publication")
                .register(meterRegistry);
        Gauge.builder("redis_health", redisHealthy, AtomicInteger::get)
                .description("Redis availability indicator (1=UP, 0=DOWN)")
                .register(meterRegistry);
        Gauge.builder("objectstore_health", objectStoreHealthy, AtomicInteger::get)
                .description("ObjectStore availability indicator (1=UP, 0=DOWN)")
                .register(meterRegistry);
    }

    public void recordOtpSent(String provider) {
        Counter.builder("otp_sent_total")
                .tag("provider", safeTag(provider))
                .description("Total OTP challenges sent")
                .register(meterRegistry)
                .increment();
    }

    public void recordOtpFailed(String reason) {
        Counter.builder("otp_failed_total")
                .tag("reason", safeTag(reason))
                .description("Total failed OTP verifications")
                .register(meterRegistry)
                .increment();
    }

    public void recordOtpLocked() {
        Counter.builder("otp_locked_total")
                .description("Total OTP challenges locked after max attempts")
                .register(meterRegistry)
                .increment();
    }

    public void recordSessionState(String state) {
        Counter.builder("session_state_total")
                .tag("state", safeTag(state))
                .description("Customer session transitions by target state")
                .register(meterRegistry)
                .increment();
    }

    public void recordOrderPlaced() {
        Counter.builder("order_placed_total")
                .description("Total customer orders placed")
                .register(meterRegistry)
                .increment();
    }

    public void recordOutboxPublished(String eventType) {
        Counter.builder("outbox_published_total")
                .tag("event_type", safeTag(eventType))
                .description("Total outbox events published to broker")
                .register(meterRegistry)
                .increment();
    }

    public void recordOutboxFailed(String eventType) {
        Counter.builder("outbox_failed_total")
                .tag("event_type", safeTag(eventType))
                .description("Total outbox events marked FAILED or DEAD_LETTER")
                .register(meterRegistry)
                .increment();
    }

    public void recordOutboxRetry(String eventType) {
        Counter.builder("outbox_retry_total")
                .tag("event_type", safeTag(eventType))
                .description("Total outbox publication retries scheduled")
                .register(meterRegistry)
                .increment();
    }

    public void recordOutboxPublishLatency(Duration duration, String eventType) {
        if (duration != null && !duration.isNegative()) {
            Timer.builder("outbox_publish_latency")
                    .tag("event_type", safeTag(eventType))
                    .description("Latency of outbox broker publish acknowledgements")
                    .register(meterRegistry)
                    .record(duration);
        }
    }

    public void recordEventProcessingLatency(Duration duration, String eventType) {
        if (duration != null && !duration.isNegative()) {
            Timer.builder("event_processing_latency")
                    .tag("event_type", safeTag(eventType))
                    .description("Latency of projection consumer event handling")
                    .register(meterRegistry)
                    .record(duration);
        }
    }

    public void setOutboxPendingCount(long pendingCount) {
        outboxPendingCount.set(Math.max(0L, pendingCount));
    }

    public void setRedisHealthy(boolean healthy) {
        redisHealthy.set(healthy ? 1 : 0);
    }

    public void setObjectStoreHealthy(boolean healthy) {
        objectStoreHealthy.set(healthy ? 1 : 0);
    }

    private String safeTag(String value) {
        if (value == null || value.isBlank()) {
            return "unknown";
        }
        return value.trim().toLowerCase();
    }
}

