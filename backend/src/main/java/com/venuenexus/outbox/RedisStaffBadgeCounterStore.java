package com.venuenexus.outbox;

import com.venuenexus.platform.redis.RedisKeys;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Atomic Redis implementation of {@link StaffBadgeCounterStore} using Lua scripts so
 * event deduplication, out-of-order session state tracking, and non-negative clamping
 * execute atomically per event.
 */
@Component
@ConditionalOnBean(StringRedisTemplate.class)
public class RedisStaffBadgeCounterStore implements StaffBadgeCounterStore {

    private static final long DEDUPE_TTL_SECONDS = 86_400L;

    private static final DefaultRedisScript<Long> PENDING_SCRIPT = new DefaultRedisScript<>("""
            if redis.call('SET', KEYS[1], '1', 'NX', 'EX', ARGV[1]) == false then
                return 0
            end
            local currentState = redis.call('GET', KEYS[3])
            if currentState == 'CLEARED' or currentState == 'PENDING' then
                return 0
            end
            redis.call('SET', KEYS[3], 'PENDING', 'EX', ARGV[1])
            return redis.call('INCR', KEYS[2])
            """, Long.class);

    private static final DefaultRedisScript<Long> CLEARED_SCRIPT = new DefaultRedisScript<>("""
            if redis.call('SET', KEYS[1], '1', 'NX', 'EX', ARGV[1]) == false then
                return 0
            end
            local currentState = redis.call('GET', KEYS[3])
            redis.call('SET', KEYS[3], 'CLEARED', 'EX', ARGV[1])
            if ARGV[2] ~= '1' or currentState == 'CLEARED' then
                return tonumber(redis.call('GET', KEYS[2]) or '0')
            end
            local val = tonumber(redis.call('GET', KEYS[2]) or '0')
            if val <= 0 then
                redis.call('SET', KEYS[2], '0')
                return 0
            end
            return redis.call('DECR', KEYS[2])
            """, Long.class);

    private final StringRedisTemplate redisTemplate;
    private final RedisKeys redisKeys;

    public RedisStaffBadgeCounterStore(StringRedisTemplate redisTemplate, RedisKeys redisKeys) {
        this.redisTemplate = Objects.requireNonNull(redisTemplate, "redisTemplate must not be null");
        this.redisKeys = Objects.requireNonNull(redisKeys, "redisKeys must not be null");
    }

    @Override
    public void recordPending(UUID eventId, UUID tenantId, UUID venueId, UUID sessionId) {
        String dedupeKey = redisKeys.staffBadgeEventDedupe(eventId);
        String counterKey = redisKeys.staffBadgeCount(tenantId, venueId);
        String sessionStateKey = sessionStateKey(tenantId, sessionId);
        redisTemplate.execute(
                PENDING_SCRIPT,
                List.of(dedupeKey, counterKey, sessionStateKey),
                String.valueOf(DEDUPE_TTL_SECONDS)
        );
    }

    @Override
    public void recordClearedFromPending(UUID eventId, UUID tenantId, UUID venueId, UUID sessionId, boolean decrementIfPending) {
        String dedupeKey = redisKeys.staffBadgeEventDedupe(eventId);
        String counterKey = redisKeys.staffBadgeCount(tenantId, venueId);
        String sessionStateKey = sessionStateKey(tenantId, sessionId);
        redisTemplate.execute(
                CLEARED_SCRIPT,
                List.of(dedupeKey, counterKey, sessionStateKey),
                String.valueOf(DEDUPE_TTL_SECONDS),
                decrementIfPending ? "1" : "0"
        );
    }

    @Override
    public long getPendingCount(UUID tenantId, UUID venueId) {
        String raw = redisTemplate.opsForValue().get(redisKeys.staffBadgeCount(tenantId, venueId));
        if (raw == null || raw.isBlank()) {
            return 0L;
        }
        return Math.max(0L, Long.parseLong(raw));
    }

    private String sessionStateKey(UUID tenantId, UUID sessionId) {
        return redisKeys.staffBadgeEventDedupe(sessionId) + ":state:" + tenantId;
    }
}

