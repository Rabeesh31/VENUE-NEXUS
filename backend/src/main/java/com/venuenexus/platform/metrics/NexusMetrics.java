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
import java.util.Set;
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
    private static final Set<String> WEBHOOK_OUTCOMES =
            Set.of("accepted", "duplicate", "invalid_signature", "publish_failed", "other");
    private static final Set<String> PAYMENT_OUTCOMES =
            Set.of("created", "paid", "failed", "cancelled", "timeout", "needs_review", "offline", "other");
    private static final Set<String> REFUND_OUTCOMES =
            Set.of("requested", "approved", "rejected", "completed", "failed", "other");
    private static final Set<String> AI_FEATURES =
            Set.of("recommendations", "chat", "search", "other");
    private static final Set<String> AI_OUTCOMES =
            Set.of("success", "error", "timeout", "disabled", "other");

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
        Gauge.builder("outbox_pending", outboxPendingCount, AtomicLong::get)
                .description("Current number of pending outbox events awaiting publication")
                .register(meterRegistry);
        Gauge.builder("redis_health", redisHealthy, AtomicInteger::get)
                .description("Redis availability indicator (1=UP, 0=DOWN)")
                .register(meterRegistry);
        Gauge.builder("objectstore_health", objectStoreHealthy, AtomicInteger::get)
                .description("ObjectStore availability indicator (1=UP, 0=DOWN)")
                .register(meterRegistry);
        registerSprint3Metrics();
    }

    private void registerSprint3Metrics() {
        for (String name : Set.of(
                "order_accepted_total",
                "payment_paid_total",
                "payment_failed_total",
                "refund_total",
                "webhook_failed_total",
                "payment_created_total",
                "payment_timeout_total",
                "payment_offline_total",
                "receipt_issued_total",
                "receipt_resent_total",
                "refund_failed_total",
                "reconciliation_runs_total",
                "reconciliation_mismatches_total")) {
            Counter.builder(name).register(meterRegistry);
        }
        for (String outcome : PAYMENT_OUTCOMES) {
            meterRegistry.counter("payment_outcome_total", "outcome", outcome);
        }
        for (String outcome : WEBHOOK_OUTCOMES) {
            meterRegistry.counter("webhook_received_total", "outcome", outcome);
        }
        for (String outcome : REFUND_OUTCOMES) {
            meterRegistry.counter("refund_outcome_total", "outcome", outcome);
        }
        for (String feature : AI_FEATURES) {
            for (String outcome : AI_OUTCOMES) {
                meterRegistry.counter("ai_call_total", "feature", feature, "outcome", outcome);
            }
            meterRegistry.counter("ai_timeout_total", "feature", feature);
        }
        Timer.builder("webhook_ingress_latency")
                .description("Webhook ingress processing latency")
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

    public void recordOrderAccepted() {
        meterRegistry.counter("order_accepted_total").increment();
    }

    public void recordPaymentPaid() {
        meterRegistry.counter("payment_paid_total").increment();
        recordPaymentOutcome("paid");
    }

    public void recordPaymentFailed() {
        meterRegistry.counter("payment_failed_total").increment();
        recordPaymentOutcome("failed");
    }

    public void recordPaymentCreated() {
        meterRegistry.counter("payment_created_total").increment();
        recordPaymentOutcome("created");
    }

    public void recordPaymentOfflineSettled() {
        meterRegistry.counter("payment_offline_total").increment();
        meterRegistry.counter("payment_paid_total").increment();
        recordPaymentOutcome("offline");
    }

    public void recordPaymentTimeout() {
        meterRegistry.counter("payment_timeout_total").increment();
        recordPaymentOutcome("timeout");
    }

    public void recordPaymentOutcome(String outcome) {
        meterRegistry.counter("payment_outcome_total", "outcome", allowedTag(outcome, PAYMENT_OUTCOMES)).increment();
    }

    public void recordReceiptIssued() {
        meterRegistry.counter("receipt_issued_total").increment();
    }

    public void recordReceiptResent() {
        meterRegistry.counter("receipt_resent_total").increment();
    }

    public void recordRefundRequested() {
        meterRegistry.counter("refund_outcome_total", "outcome", "requested").increment();
    }

    public void recordRefundApproved() {
        meterRegistry.counter("refund_outcome_total", "outcome", "approved").increment();
    }

    public void recordRefundRejected() {
        meterRegistry.counter("refund_outcome_total", "outcome", "rejected").increment();
    }

    public void recordRefund() {
        meterRegistry.counter("refund_total").increment();
        meterRegistry.counter("refund_outcome_total", "outcome", "completed").increment();
    }

    public void recordRefundFailed() {
        meterRegistry.counter("refund_failed_total").increment();
        meterRegistry.counter("refund_outcome_total", "outcome", "failed").increment();
    }

    public void recordReconciliationRun(int mismatches) {
        meterRegistry.counter("reconciliation_runs_total").increment();
        if (mismatches > 0) {
            meterRegistry.counter("reconciliation_mismatches_total").increment(mismatches);
        }
    }

    public void recordWebhookReceived(String outcome) {
        meterRegistry.counter("webhook_received_total", "outcome",
                allowedTag(outcome, WEBHOOK_OUTCOMES)).increment();
    }

    public void recordWebhookFailed() {
        meterRegistry.counter("webhook_failed_total").increment();
    }

    public void recordWebhookIngressLatency(Duration duration) {
        if (duration != null && !duration.isNegative()) {
            meterRegistry.timer("webhook_ingress_latency").record(duration);
        }
    }

    public void recordAiCall(String feature, String outcome) {
        meterRegistry.counter("ai_call_total",
                "feature", allowedTag(feature, AI_FEATURES),
                "outcome", allowedTag(outcome, AI_OUTCOMES)).increment();
    }

    public void recordAiTimeout(String feature) {
        meterRegistry.counter("ai_timeout_total",
                "feature", allowedTag(feature, AI_FEATURES)).increment();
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

    private String allowedTag(String value, Set<String> allowedValues) {
        String normalized = safeTag(value);
        return allowedValues.contains(normalized) ? normalized : "other";
    }
}

