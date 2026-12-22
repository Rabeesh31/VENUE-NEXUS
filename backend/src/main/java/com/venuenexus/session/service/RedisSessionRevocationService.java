package com.venuenexus.session.service;

import com.venuenexus.platform.redis.RedisAtomicPrimitives;
import com.venuenexus.platform.redis.RedisKeys;
import com.venuenexus.session.config.SessionProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Redis-backed session revocation set and activity update throttle reusing Phase 1 {@link RedisKeys}
 * and {@link RedisAtomicPrimitives}.
 */
@Service
public class RedisSessionRevocationService implements SessionRevocationRegistry {

    private final RedisAtomicPrimitives redisPrimitives;
    private final RedisKeys redisKeys;
    private final SessionProperties properties;
    private final Clock clock;

    public RedisSessionRevocationService(
            RedisAtomicPrimitives redisPrimitives,
            RedisKeys redisKeys,
            SessionProperties properties,
            Clock clock
    ) {
        this.redisPrimitives = Objects.requireNonNull(redisPrimitives, "redisPrimitives must not be null");
        this.redisKeys = Objects.requireNonNull(redisKeys, "redisKeys must not be null");
        this.properties = Objects.requireNonNull(properties, "properties must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    @Override
    public void revoke(UUID sessionId, Instant expiresAt) {
        Objects.requireNonNull(sessionId, "sessionId must not be null");
        if (expiresAt == null) {
            return;
        }
        Duration ttl = Duration.between(Instant.now(clock), expiresAt);
        if (ttl.isPositive()) {
            redisPrimitives.setFlagWithTtl(redisKeys.sessionRevoked(sessionId), ttl);
        }
    }

    public boolean isRevoked(UUID sessionId) {
        Objects.requireNonNull(sessionId, "sessionId must not be null");
        return redisPrimitives.hasFlag(redisKeys.sessionRevoked(sessionId));
    }

    /**
     * Atomically marks an activity touch window ({@code SET NX EX}) so {@code last_activity_at}
     * is persisted at most once per throttle interval.
     */
    public boolean tryAcquireActivityTouch(UUID sessionId) {
        Objects.requireNonNull(sessionId, "sessionId must not be null");
        Duration throttle = Duration.ofSeconds(properties.getActivityThrottleSeconds());
        return redisPrimitives.trySetIfAbsent(redisKeys.sessionActivityThrottle(sessionId), throttle);
    }
}
