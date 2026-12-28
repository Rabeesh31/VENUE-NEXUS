package com.venuenexus.platform.redis;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

/**
 * Cluster-safe Redis primitives over {@link StringRedisTemplate}.
 * Every Lua script operates on exactly one key ({@code KEYS[1]}) to prevent Redis Cluster
 * {@code CROSSSLOT} errors while preserving atomic counter expiry initialization.
 */
@Component
public class RedisAtomicPrimitives {

    private static final String INCREMENT_WINDOW_LUA = """
            local n = redis.call('INCR', KEYS[1])
            if n == 1 then
              redis.call('EXPIRE', KEYS[1], tonumber(ARGV[1]))
            end
            local ttl = redis.call('TTL', KEYS[1])
            if ttl < 0 then
              ttl = tonumber(ARGV[1])
            end
            return {n, ttl}
            """;

    private static final String CHECK_AND_INCREMENT_LUA = """
            local limit = tonumber(ARGV[1])
            local window = tonumber(ARGV[2])
            local current = tonumber(redis.call('GET', KEYS[1]) or '0')
            if current >= limit then
              local ttl = redis.call('TTL', KEYS[1])
              if ttl < 0 then ttl = window end
              return {0, ttl}
            end
            local n = redis.call('INCR', KEYS[1])
            if n == 1 then
              redis.call('EXPIRE', KEYS[1], window)
            end
            return {1, 0}
            """;

    @SuppressWarnings("rawtypes")
    private static final DefaultRedisScript<List> INCREMENT_SCRIPT =
            new DefaultRedisScript<>(INCREMENT_WINDOW_LUA, List.class);

    @SuppressWarnings("rawtypes")
    private static final DefaultRedisScript<List> CHECK_AND_INCREMENT_SCRIPT =
            new DefaultRedisScript<>(CHECK_AND_INCREMENT_LUA, List.class);

    private final StringRedisTemplate redis;

    public RedisAtomicPrimitives(StringRedisTemplate redis) {
        this.redis = Objects.requireNonNull(redis, "redis must not be null");
    }

    /**
     * Checks whether a counter has reached {@code maxAllowed} without incrementing it.
     *
     * @return {@code 0} if below limit, or remaining TTL seconds ({@code >= 1}) if blocked.
     */
    public long checkCounterCap(String key, int maxAllowed, long fallbackWindowSeconds) {
        if (maxAllowed <= 0) {
            return 0L;
        }
        String raw = redis.opsForValue().get(key);
        long current = raw == null ? 0L : Long.parseLong(raw);
        if (current < maxAllowed) {
            return 0L;
        }
        return remainingTtlSeconds(key, fallbackWindowSeconds);
    }

    /**
     * Atomically increments a single-key fixed-window counter and sets its TTL on first hit.
     *
     * @return current count after increment.
     */
    public long incrementWindowCounter(String key, long windowSeconds) {
        @SuppressWarnings("unchecked")
        List<Object> result = redis.execute(INCREMENT_SCRIPT, List.of(key), String.valueOf(windowSeconds));
        if (result == null || result.isEmpty()) {
            throw new IllegalStateException("Redis increment script returned empty result");
        }
        return ((Number) result.get(0)).longValue();
    }

    /**
     * Atomically checks {@code maxAllowed} and increments a single-key counter if permitted.
     *
     * @return {@code 0} if allowed and incremented, or remaining retry-after seconds ({@code >= 1}) if blocked.
     */
    public long checkAndIncrementWindow(String key, int maxAllowed, long windowSeconds) {
        if (maxAllowed <= 0) {
            return 0L;
        }
        @SuppressWarnings("unchecked")
        List<Object> result = redis.execute(
                CHECK_AND_INCREMENT_SCRIPT,
                List.of(key),
                String.valueOf(maxAllowed),
                String.valueOf(windowSeconds));
        if (result == null || result.size() < 2) {
            throw new IllegalStateException("Redis rate-limit script returned invalid result");
        }
        long allowed = ((Number) result.get(0)).longValue();
        long retryAfter = ((Number) result.get(1)).longValue();
        return allowed == 1L ? 0L : Math.max(1L, retryAfter);
    }

    /**
     * Attempts to set a short-lived marker using {@code SET NX EX} (cooldowns, activity throttles).
     *
     * @return {@code true} if acquired, {@code false} if already present.
     */
    public boolean trySetIfAbsent(String key, Duration ttl) {
        return Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key, "1", ttl));
    }

    public void setFlagWithTtl(String key, Duration ttl) {
        if (ttl != null && !ttl.isNegative() && !ttl.isZero()) {
            redis.opsForValue().set(key, "1", ttl);
        }
    }

    public boolean hasFlag(String key) {
        return Boolean.TRUE.equals(redis.hasKey(key));
    }

    public long remainingTtlSeconds(String key, long fallbackSeconds) {
        Long ttl = redis.getExpire(key);
        return (ttl == null || ttl < 0) ? Math.max(1L, fallbackSeconds) : Math.max(1L, ttl);
    }
}
