package com.venuenexus.session.service;

import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.session.config.SessionProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * Redis-backed session and order-view credential revocation store with a bounded paid handoff.
 * Security-sensitive reads fail closed when Redis is unavailable.
 */
@Service
public class RedisSessionRevocationService implements SessionRevocationRegistry {

    private static final Logger log = LoggerFactory.getLogger(RedisSessionRevocationService.class);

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
        this.redisTemplate = Objects.requireNonNull(redisTemplate, "redisTemplate must not be null");
        this.properties = Objects.requireNonNull(properties, "properties must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    @Override
    public void revoke(UUID sessionId, Instant expiresAt) {
        Objects.requireNonNull(sessionId, "sessionId must not be null");
        if (expiresAt == null) {
            return;
        }
        Duration ttl = Duration.between(clock.instant(), expiresAt);
        if (ttl.isPositive()) {
            try {
                redisTemplate.opsForValue().set(RedisKeys.revokedSession(sessionId), MARKER_REVOKED, ttl);
            } catch (RuntimeException ex) {
                log.error("Failed to write session revocation marker [sessionId={}]: {}",
                        sessionId, ex.getClass().getSimpleName());
                throw new ApiException(ErrorCode.INTERNAL_ERROR, "Failed to record session revocation", ex);
            }
        }
    }

    @Override
    public void markPaidHandoff(UUID sessionId, Duration graceDuration) {
        Objects.requireNonNull(sessionId, "sessionId must not be null");
        if (graceDuration == null || !graceDuration.isPositive()) {
            return;
        }
        try {
            redisTemplate.opsForValue().set(
                    RedisKeys.revokedSession(sessionId),
                    MARKER_PAID_HANDOFF,
                    graceDuration);
        } catch (RuntimeException ex) {
            log.error("Failed to write PAID_HANDOFF marker [sessionId={}]: {}",
                    sessionId, ex.getClass().getSimpleName());
            throw new ApiException(ErrorCode.INTERNAL_ERROR, "Failed to record paid handoff window", ex);
        }
    }

    public boolean isRevoked(UUID sessionId) {
        return getRevocationState(sessionId) != RevocationState.NONE;
    }

    public RevocationState getRevocationState(UUID sessionId) {
        Objects.requireNonNull(sessionId, "sessionId must not be null");
        String key = RedisKeys.revokedSession(sessionId);
        try {
            Boolean hasKey = redisTemplate.hasKey(key);
            if (hasKey == null) {
                throw new ApiException(ErrorCode.AUTH_TOKEN_REVOKED, "Session revocation check unavailable");
            }
            if (!Boolean.TRUE.equals(hasKey)) {
                return RevocationState.NONE;
            }
            String marker = redisTemplate.opsForValue().get(key);
            return MARKER_PAID_HANDOFF.equals(marker) ? RevocationState.PAID_HANDOFF : RevocationState.REVOKED;
        } catch (ApiException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            log.error("Redis unavailable during session revocation lookup [sessionId={}]; failing closed: {}",
                    sessionId, ex.getClass().getSimpleName());
            throw new ApiException(ErrorCode.AUTH_TOKEN_REVOKED, "Session revocation check failed", ex);
        }
    }

    @Override
    public void revokeOrderView(String jti, Instant expiresAt) {
        if (jti == null || jti.isBlank() || expiresAt == null) {
            return;
        }
        Duration ttl = Duration.between(clock.instant(), expiresAt);
        if (ttl.isPositive()) {
            try {
                redisTemplate.opsForValue().set(RedisKeys.orderViewRevoked(jti), MARKER_REVOKED, ttl);
            } catch (RuntimeException ex) {
                log.error("Failed to write order-view revocation marker: {}", ex.getClass().getSimpleName());
                throw new ApiException(ErrorCode.INTERNAL_ERROR, "Failed to record order-view revocation", ex);
            }
        }
    }

    public boolean isOrderViewRevoked(String jti) {
        if (jti == null || jti.isBlank()) {
            return true;
        }
        try {
            Boolean hasKey = redisTemplate.hasKey(RedisKeys.orderViewRevoked(jti));
            if (hasKey == null) {
                throw new ApiException(ErrorCode.ORDER_VIEW_EXPIRED, "Order-view revocation check unavailable");
            }
            return Boolean.TRUE.equals(hasKey);
        } catch (ApiException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            log.error("Redis unavailable during order-view revocation lookup; failing closed: {}",
                    ex.getClass().getSimpleName());
            throw new ApiException(ErrorCode.ORDER_VIEW_EXPIRED, "Order-view revocation check failed", ex);
        }
    }

    public boolean tryAcquireActivityTouch(UUID sessionId) {
        Objects.requireNonNull(sessionId, "sessionId must not be null");
        Duration throttle = Duration.ofSeconds(properties.getActivityThrottleSeconds());
        try {
            return Boolean.TRUE.equals(
                    redisTemplate.opsForValue().setIfAbsent(RedisKeys.activityTouch(sessionId), MARKER_REVOKED, throttle));
        } catch (RuntimeException ex) {
            log.warn("Activity throttle Redis lookup failed [sessionId={}]: {}",
                    sessionId, ex.getClass().getSimpleName());
            return false;
        }
    }

    public enum RevocationState {
        NONE,
        PAID_HANDOFF,
        REVOKED
    }
}
