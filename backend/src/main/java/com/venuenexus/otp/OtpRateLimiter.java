package com.venuenexus.otp;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Core-level OTP abuse protection (independent of edge gateway limits).
 */
public interface OtpRateLimiter {

    void acquireSend(SendLimitKeys keys);

    void lock(UUID tenantId, String mobileHash);

    long lockoutRemainingSeconds(UUID tenantId, String mobileHash, OffsetDateTime lockedUntil);
}
