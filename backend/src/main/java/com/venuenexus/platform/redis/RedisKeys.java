package com.venuenexus.platform.redis;

import com.venuenexus.config.NexusProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Canonical Redis key naming conventions for Sprint 2 ephemeral state.
 * Never embeds raw mobile numbers, OTP values, IP addresses, or plain tokens in key names;
 * hashed identifiers (64-char SHA-256 hex) are enforced by construction.
 */
@Component
public class RedisKeys {

    public static final String DEFAULT_PREFIX = "nexus:s2";
    private static final Pattern HEX_64_PATTERN = Pattern.compile("^[0-9a-f]{64}$");

    private final String prefix;

    @Autowired
    public RedisKeys(NexusProperties properties) {
        this(properties != null && properties.getRedis() != null
                ? properties.getRedis().getKeyPrefix()
                : DEFAULT_PREFIX);
    }

    public RedisKeys(String prefix) {
        if (prefix == null || prefix.isBlank()) {
            throw new IllegalArgumentException("Redis key prefix must not be blank");
        }
        String cleaned = prefix.trim();
        this.prefix = cleaned.endsWith(":") ? cleaned.substring(0, cleaned.length() - 1) : cleaned;
    }

    public String otpResendCooldown(UUID tenantId, UUID venueId, String mobileHash) {
        return key("otp", "cooldown", requireId(tenantId, "tenantId"), requireId(venueId, "venueId"),
                requireHexHash(mobileHash, "mobileHash"));
    }

    public String otpHourlyNumberCap(UUID tenantId, String mobileHash) {
        return key("otp", "cap", "number", requireId(tenantId, "tenantId"),
                requireHexHash(mobileHash, "mobileHash"));
    }

    public String otpHourlyResourceCap(UUID tenantId, UUID resourceId) {
        return key("otp", "cap", "resource", requireId(tenantId, "tenantId"),
                requireId(resourceId, "resourceId"));
    }

    public String otpIpRateLimit(String ipHash) {
        return key("otp", "limit", "ip", requireHexHash(ipHash, "ipHash"));
    }

    public String otpDeviceRateLimit(String deviceHash) {
        return key("otp", "limit", "device", requireHexHash(deviceHash, "deviceHash"));
    }

    public String otpLockout(UUID tenantId, String mobileHash) {
        return key("otp", "lockout", requireId(tenantId, "tenantId"),
                requireHexHash(mobileHash, "mobileHash"));
    }

    public String sessionRevoked(UUID sessionId) {
        return key("session", "revoked", requireId(sessionId, "sessionId"));
    }

    public String sessionActivityThrottle(UUID sessionId) {
        return key("session", "activity", requireId(sessionId, "sessionId"));
    }

    /**
     * Pending-confirmation counter key maintained by {@code StaffBadgeProjection}.
     */
    public String staffBadgeCount(UUID tenantId, UUID venueId) {
        return key("projection", "staff-badge", requireId(tenantId, "tenantId"),
                requireId(venueId, "venueId"));
    }

    public String staffBadgeEventDedupe(UUID eventId) {
        return key("projection", "staff-badge", "dedupe", requireId(eventId, "eventId"));
    }

    public String rateLimit(String scope, String subjectHash) {
        return key("ratelimit", requireSegment(scope, "scope"),
                requireHexHash(subjectHash, "subjectHash"));
    }

    public String idempotencyLock(UUID tenantId, String scope, String keyHash) {
        return key("idempotency", requireId(tenantId, "tenantId"),
                requireSegment(scope, "scope"), requireHexHash(keyHash, "keyHash"));
    }

    /**
     * Conditional Day 7 group invitation key (FR-2-10, OPEN).
     */
    public String groupInvitation(UUID tenantId, String inviteTokenHash) {
        return key("session", "invite", requireId(tenantId, "tenantId"),
                requireHexHash(inviteTokenHash, "inviteTokenHash"));
    }

    public static String sha256Hex(String rawValue) {
        if (rawValue == null || rawValue.isBlank()) {
            throw new IllegalArgumentException("Input to hash must not be blank");
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(rawValue.trim().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(bytes);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private String key(String... segments) {
        return prefix + ":" + String.join(":", segments);
    }

    private static String requireId(UUID id, String name) {
        return Objects.requireNonNull(id, name + " must not be null").toString();
    }

    private static String requireSegment(String segment, String name) {
        if (segment == null || segment.isBlank() || segment.contains(":")) {
            throw new IllegalArgumentException(name + " must be non-blank and must not contain ':'");
        }
        return segment.trim();
    }

    private static String requireHexHash(String hash, String name) {
        if (hash == null || !HEX_64_PATTERN.matcher(hash).matches()) {
            throw new IllegalArgumentException(name + " must be a 64-character lowercase SHA-256 hex digest");
        }
        return hash;
    }
}

