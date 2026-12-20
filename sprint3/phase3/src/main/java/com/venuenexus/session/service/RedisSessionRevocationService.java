package com.venuenexus.session.service;

import com.venuenexus.session.config.SessionProperties;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Redis-backed session credential revocation set (supporting {@code PAID_HANDOFF} marker),
 * order-view token {@code jti} revocation set, and 30-second activity update throttle.
 */
@Service
public class RedisSessionRevocationService implements SessionRevocationRegistry {

    public static final String MARKER_REVOKED = "1";
    public static final String MARKER_PAID_HANDOFF = "PAID_HANDOFF";

    private final StringRedisTemplate redisTemplate;
    private final SessionProperties properties;
    private final Clock clock;

    public RedisSessionRevocationService(
            StringRedisTemplate redisTemplate,
            SessionProperties properties,
            Clock clock
    ) {
        this.redisTemplate = redisTemplate;
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    public void revoke(UUID sessionId, Instant expiresAt) {
        Objects.requireNonNull(sessionId, "sessionId must not be null");
        if (expiresAt == null) {
            return;
        }
        Duration ttl = Duration.between(Instant.now(clock), expiresAt);
        if (ttl.isPositive()) {
            redisTemplate.opsForValue().set(RedisKeys.revokedSession(sessionId), MARKER_REVOKED, ttl);
        }
    }

    @Override
    public void markPaidHandoff(UUID sessionId, Duration graceDuration) {
        Objects.requireNonNull(sessionId, "sessionId must not be null");
        if (graceDuration == null || !graceDuration.isPositive()) {
            return;
        }
        redisTemplate.opsForValue().set(RedisKeys.revokedSession(sessionId), MARKER_PAID_HANDOFF, graceDuration);
    }

    public boolean isRevoked(UUID sessionId) {
        return Boolean.TRUE.equals(redisTemplate.hasKey(RedisKeys.revokedSession(sessionId)));
    }

    public RevocationState getRevocationState(UUID sessionId) {
        String marker = redisTemplate.opsForValue().get(RedisKeys.revokedSession(sessionId));
        if (marker == null) {
            return RevocationState.NONE;
        }
        if (MARKER_PAID_HANDOFF.equals(marker)) {
            return RevocationState.PAID_HANDOFF;
        }
        return RevocationState.REVOKED;
    }

    @Override
    public void revokeOrderView(String jti, Instant expiresAt) {
        if (jti == null || jti.isBlank() || expiresAt == null) {
            return;
        }
        Duration ttl = Duration.between(Instant.now(clock), expiresAt);
        if (ttl.isPositive()) {
            redisTemplate.opsForValue().set(RedisKeys.orderViewRevoked(jti), MARKER_REVOKED, ttl);
        }
    }

    /**
     * Fail-closed lookup: propagates Redis exceptions if revocation state cannot be verified,
     * so callers refuse order-view tokens when revocation store is unreachable (Step 3.4).
     */
    public boolean isOrderViewRevoked(String jti) {
        if (jti == null || jti.isBlank()) {
            return true;
        }
        return Boolean.TRUE.equals(redisTemplate.hasKey(RedisKeys.orderViewRevoked(jti)));
    }

    /**
     * Atomically marks an activity touch window ({@code SET NX EX 30}) so {@code last_activity_at}
     * is persisted at most once per throttle interval.
     */
    public boolean tryAcquireActivityTouch(UUID sessionId) {
        Duration throttle = Duration.ofSeconds(properties.getActivityThrottleSeconds());
        return Boolean.TRUE.equals(
                redisTemplate.opsForValue().setIfAbsent(RedisKeys.activityTouch(sessionId), MARKER_REVOKED, throttle)
        );
    }

    public enum RevocationState {
        NONE,
        PAID_HANDOFF,
        REVOKED
    }
}
