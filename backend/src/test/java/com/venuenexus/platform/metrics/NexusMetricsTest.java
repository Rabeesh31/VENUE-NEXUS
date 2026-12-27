package com.venuenexus.platform.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class NexusMetricsTest {

    @Test
    @DisplayName("Records Sprint 2 OTP, session, order, outbox, and health metrics with low-cardinality tags only")
    void recordsExpectedCountersAndGauges() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        NexusMetrics metrics = new NexusMetrics(registry);

        metrics.recordOtpSent("mock");
        metrics.recordOtpFailed("expired");
        metrics.recordOtpLocked();
        metrics.recordSessionState("ACTIVE");
        metrics.recordOrderPlaced();
        metrics.recordOutboxPublished("session.activated");
        metrics.recordOutboxFailed("order.placed");
        metrics.recordOutboxRetry("order.placed");
        metrics.recordOutboxPublishLatency(Duration.ofMillis(12), "session.activated");
        metrics.recordEventProcessingLatency(Duration.ofMillis(4), "session.activated");
        metrics.setOutboxPendingCount(7L);
        metrics.setRedisHealthy(true);
        metrics.setObjectStoreHealthy(false);

        assertThat(registry.get("otp_sent_total").tag("provider", "mock").counter().count()).isEqualTo(1.0);
        assertThat(registry.get("otp_failed_total").tag("reason", "expired").counter().count()).isEqualTo(1.0);
        assertThat(registry.get("otp_locked_total").counter().count()).isEqualTo(1.0);
        assertThat(registry.get("session_state_total").tag("state", "active").counter().count()).isEqualTo(1.0);
        assertThat(registry.get("order_placed_total").counter().count()).isEqualTo(1.0);
        assertThat(registry.get("outbox_published_total").counter().count()).isEqualTo(1.0);
        assertThat(registry.get("outbox_failed_total").counter().count()).isEqualTo(1.0);
        assertThat(registry.get("outbox_retry_total").counter().count()).isEqualTo(1.0);
        assertThat(registry.get("outbox_pending_count").gauge().value()).isEqualTo(7.0);
        assertThat(registry.get("redis_health").gauge().value()).isEqualTo(1.0);
        assertThat(registry.get("objectstore_health").gauge().value()).isEqualTo(0.0);

        for (Meter meter : registry.getMeters()) {
            assertThat(meter.getId().getTags())
                    .noneMatch(t -> t.getKey().matches("(?i).*(mobile|phone|otp|token|user|session).*"));
        }
    }
}

