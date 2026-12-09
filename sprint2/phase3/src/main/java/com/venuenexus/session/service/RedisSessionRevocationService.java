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
 * Redis-backed session credential revocation set and 30-second activity update throttle.
 */
@Service
public class RedisSessionRevocationService implements SessionRevocationRegistry {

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
            redisTemplate.opsForValue().set(RedisKeys.revokedSession(sessionId), "1", ttl);
        }
    }

    public boolean isRevoked(UUID sessionId) {
        return Boolean.TRUE.equals(redisTemplate.hasKey(RedisKeys.revokedSession(sessionId)));
    }

    /**
     * Atomically marks an activity touch window ({@code SET NX EX 30}) so {@code last_activity_at}
     * is persisted at most once per throttle interval.
     */
    public boolean tryAcquireActivityTouch(UUID sessionId) {
        Duration throttle = Duration.ofSeconds(properties.getActivityThrottleSeconds());
        return Boolean.TRUE.equals(
                redisTemplate.opsForValue().setIfAbsent(RedisKeys.activityTouch(sessionId), "1", throttle)
        );
    }
}
