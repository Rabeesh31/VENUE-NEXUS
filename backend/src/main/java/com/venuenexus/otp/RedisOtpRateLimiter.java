package com.venuenexus.otp;

import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.config.OtpProperties;
import com.venuenexus.platform.redis.RedisAtomicPrimitives;
import com.venuenexus.platform.redis.RedisKeys;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Redis-backed OTP rate limiter built on Phase 1 cluster-safe single-key {@link RedisKeys}
 * and {@link RedisAtomicPrimitives}.
 */
@Component
public class RedisOtpRateLimiter implements OtpRateLimiter {

    private static final Logger log = LoggerFactory.getLogger(RedisOtpRateLimiter.class);
    private static final long HOUR_SECONDS = 3600L;
    private static final long MINUTE_SECONDS = 60L;

    private final RedisAtomicPrimitives redisPrimitives;
    private final RedisKeys redisKeys;
    private final OtpProperties props;
    private final Clock clock;

    public RedisOtpRateLimiter(
            RedisAtomicPrimitives redisPrimitives,
            RedisKeys redisKeys,
            OtpProperties props,
            Clock clock
    ) {
        this.redisPrimitives = Objects.requireNonNull(redisPrimitives);
        this.redisKeys = Objects.requireNonNull(redisKeys);
        this.props = Objects.requireNonNull(props);
        this.clock = Objects.requireNonNull(clock);
    }

    @Override
    public void acquireSend(SendLimitKeys keys) {
        Objects.requireNonNull(keys, "keys must not be null");
        long lockoutSeconds = props.getLockoutMinutes() * 60L;

        String lockKey = redisKeys.otpLockout(keys.tenantId(), keys.mobileHash());
        if (redisPrimitives.hasFlag(lockKey)) {
            throw rateLimited("lockout", redisPrimitives.remainingTtlSeconds(lockKey, lockoutSeconds));
        }

        String cooldownKey = redisKeys.otpResendCooldown(keys.tenantId(), keys.venueId(), keys.mobileHash());
        if (props.getResendCooldownSeconds() > 0 && redisPrimitives.hasFlag(cooldownKey)) {
            throw rateLimited("cooldown", redisPrimitives.remainingTtlSeconds(cooldownKey, props.getResendCooldownSeconds()));
        }

        String numberKey = redisKeys.otpHourlyNumberCap(keys.tenantId(), keys.mobileHash());
        String resourceKey = redisKeys.otpHourlyResourceCap(keys.tenantId(), keys.resourceId());
        String ipKey = keys.ipHash() != null ? redisKeys.otpIpRateLimit(keys.ipHash()) : null;
        String deviceKey = keys.deviceHash() != null ? redisKeys.otpDeviceRateLimit(keys.deviceHash()) : null;

        // Pre-check all caps before incrementing any counter so one blocked limit does not drain others.
        checkCapReadOnly("number-cap", numberKey, props.getMaxSendsPerNumberPerHour(), HOUR_SECONDS);
        checkCapReadOnly("resource-cap", resourceKey, props.getMaxSendsPerResourcePerHour(), HOUR_SECONDS);
        if (ipKey != null) {
            checkCapReadOnly("ip-limit", ipKey, props.getMaxRequestsPerIpPerMinute(), MINUTE_SECONDS);
        }
        if (deviceKey != null) {
            checkCapReadOnly("device-cap", deviceKey, props.getMaxRequestsPerDevicePerHour(), HOUR_SECONDS);
        }

        enforceAndIncrement("number-cap", numberKey, props.getMaxSendsPerNumberPerHour(), HOUR_SECONDS);
        enforceAndIncrement("resource-cap", resourceKey, props.getMaxSendsPerResourcePerHour(), HOUR_SECONDS);
        if (ipKey != null) {
            enforceAndIncrement("ip-limit", ipKey, props.getMaxRequestsPerIpPerMinute(), MINUTE_SECONDS);
        }
        if (deviceKey != null) {
            enforceAndIncrement("device-cap", deviceKey, props.getMaxRequestsPerDevicePerHour(), HOUR_SECONDS);
        }

        if (props.getResendCooldownSeconds() > 0
                && !redisPrimitives.trySetIfAbsent(cooldownKey, Duration.ofSeconds(props.getResendCooldownSeconds()))) {
            throw rateLimited("cooldown",
                    redisPrimitives.remainingTtlSeconds(cooldownKey, props.getResendCooldownSeconds()));
        }
    }

    @Override
    public void lock(UUID tenantId, String mobileHash) {
        String lockKey = redisKeys.otpLockout(tenantId, mobileHash);
        redisPrimitives.setFlagWithTtl(lockKey, Duration.ofMinutes(props.getLockoutMinutes()));
    }

    @Override
    public long lockoutRemainingSeconds(UUID tenantId, String mobileHash, OffsetDateTime lockedUntil) {
        String lockKey = redisKeys.otpLockout(tenantId, mobileHash);
        if (redisPrimitives.hasFlag(lockKey)) {
            return redisPrimitives.remainingTtlSeconds(lockKey, props.getLockoutMinutes() * 60L);
        }
        if (lockedUntil != null) {
            long seconds = Duration.between(Instant.now(clock), lockedUntil.toInstant()).getSeconds();
            if (seconds > 0) {
                return seconds;
            }
        }
        return props.getLockoutMinutes() * 60L;
    }

    private void checkCapReadOnly(String reason, String key, int maxAllowed, long windowSeconds) {
        long retryAfter = redisPrimitives.checkCounterCap(key, maxAllowed, windowSeconds);
        if (retryAfter > 0L) {
            throw rateLimited(reason, retryAfter);
        }
    }

    private void enforceAndIncrement(String reason, String key, int maxAllowed, long windowSeconds) {
        long retryAfter = redisPrimitives.checkAndIncrementWindow(key, maxAllowed, windowSeconds);
        if (retryAfter > 0L) {
            throw rateLimited(reason, retryAfter);
        }
    }

    private static ApiException rateLimited(String reason, long retryAfterSeconds) {
        long bounded = Math.max(1L, retryAfterSeconds);
        log.warn("OTP send/verify rate limited reason={} retryAfterSeconds={}", reason, bounded);
        return new ApiException(
                ErrorCode.OTP_RATE_LIMITED,
                ErrorCode.OTP_RATE_LIMITED.getDefaultMessage(),
                null,
                bounded);
    }
}
