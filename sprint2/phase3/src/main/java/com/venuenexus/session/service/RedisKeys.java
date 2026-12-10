package com.venuenexus.session.service;

import java.util.UUID;

/**
 * Centralized Redis key builders aligned with Phase 1 {@code com.venuenexus.platform.redis.RedisKeys}
 * ({@code nexus:s2:session:*}).
 */
public final class RedisKeys {

    public static final String DEFAULT_PREFIX = "nexus:s2";

    private RedisKeys() {
    }

    public static String revokedSession(UUID sessionId) {
        return DEFAULT_PREFIX + ":session:revoked:" + sessionId;
    }

    public static String activityTouch(UUID sessionId) {
        return DEFAULT_PREFIX + ":session:activity:" + sessionId;
    }
}
