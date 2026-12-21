package com.venuenexus.session.service;

import java.util.UUID;

/**
 * Centralized Redis key builders aligned with Phase 1 {@code com.venuenexus.platform.redis.RedisKeys}.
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

    public static String orderViewRevoked(String jti) {
        return DEFAULT_PREFIX + ":session:order-view:revoked:" + jti;
    }

    public static String liveOpsCache(UUID tenantId, UUID venueId) {
        return DEFAULT_PREFIX + ":ops:live:" + tenantId + ":" + venueId;
    }

    public static String notificationUnread(UUID tenantId, UUID venueId, UUID userId) {
        return DEFAULT_PREFIX + ":notif:unread:" + tenantId + ":" + venueId + ":" + userId;
    }
}
