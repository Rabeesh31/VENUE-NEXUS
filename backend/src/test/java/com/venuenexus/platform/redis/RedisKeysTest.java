package com.venuenexus.platform.redis;

import com.venuenexus.config.NexusProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RedisKeysTest {

    private final UUID tenantId = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private final UUID venueId = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private final UUID resourceId = UUID.fromString("33333333-3333-3333-3333-333333333333");
    private final UUID sessionId = UUID.fromString("44444444-4444-4444-4444-444444444444");
    private final UUID eventId = UUID.fromString("55555555-5555-5555-5555-555555555555");

    @Test
    @DisplayName("Builds tenant-scoped OTP, session, projection, rate-limit, idempotency, and invite keys")
    void buildsExpectedKeysWithoutRawPii() {
        RedisKeys keys = new RedisKeys(new NexusProperties());
        String mobileHash = RedisKeys.sha256Hex("+919876543210");
        String ipHash = RedisKeys.sha256Hex("203.0.113.10");
        String deviceHash = RedisKeys.sha256Hex("device-fp-1");
        String keyHash = RedisKeys.sha256Hex("idem-key-1");
        String inviteHash = RedisKeys.sha256Hex("invite-token-1");

        assertThat(keys.otpResendCooldown(tenantId, venueId, mobileHash))
                .isEqualTo("nexus:s2:otp:cooldown:" + tenantId + ":" + venueId + ":" + mobileHash)
                .doesNotContain("9876543210");
        assertThat(keys.otpHourlyNumberCap(tenantId, mobileHash))
                .isEqualTo("nexus:s2:otp:cap:number:" + tenantId + ":" + mobileHash);
        assertThat(keys.otpHourlyResourceCap(tenantId, resourceId))
                .isEqualTo("nexus:s2:otp:cap:resource:" + tenantId + ":" + resourceId);
        assertThat(keys.otpIpRateLimit(ipHash))
                .isEqualTo("nexus:s2:otp:limit:ip:" + ipHash);
        assertThat(keys.otpDeviceRateLimit(deviceHash))
                .isEqualTo("nexus:s2:otp:limit:device:" + deviceHash);
        assertThat(keys.otpLockout(tenantId, mobileHash))
                .isEqualTo("nexus:s2:otp:lockout:" + tenantId + ":" + mobileHash);
        assertThat(keys.sessionRevoked(sessionId))
                .isEqualTo("nexus:s2:session:revoked:" + sessionId);
        assertThat(keys.sessionActivityThrottle(sessionId))
                .isEqualTo("nexus:s2:session:activity:" + sessionId);
        assertThat(keys.staffBadgeCount(tenantId, venueId))
                .isEqualTo("nexus:s2:projection:staff-badge:" + tenantId + ":" + venueId);
        assertThat(keys.staffBadgeEventDedupe(eventId))
                .isEqualTo("nexus:s2:projection:staff-badge:dedupe:" + eventId);
        assertThat(keys.rateLimit("qr-resolve", ipHash))
                .isEqualTo("nexus:s2:ratelimit:qr-resolve:" + ipHash);
        assertThat(keys.idempotencyLock(tenantId, "order", keyHash))
                .isEqualTo("nexus:s2:idempotency:" + tenantId + ":order:" + keyHash);
        assertThat(keys.groupInvitation(tenantId, inviteHash))
                .isEqualTo("nexus:s2:session:invite:" + tenantId + ":" + inviteHash);
    }

    @Test
    @DisplayName("Rejects raw mobile numbers or non-SHA256 inputs in hash-required key builders")
    void rejectsRawMobileNumberInKeyBuilder() {
        RedisKeys keys = new RedisKeys("nexus:s2");
        assertThatThrownBy(() -> keys.otpHourlyNumberCap(tenantId, "+919876543210"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("64-character lowercase SHA-256 hex");
        assertThatThrownBy(() -> keys.otpLockout(tenantId, "482913"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}

