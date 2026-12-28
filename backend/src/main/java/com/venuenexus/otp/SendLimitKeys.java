package com.venuenexus.otp;

import java.util.UUID;

/**
 * Hashed/scoped identifiers used for OTP rate-limit checks. {@code ipHash} and {@code deviceHash}
 * may be null when not supplied.
 */
public record SendLimitKeys(
        UUID tenantId,
        UUID venueId,
        UUID resourceId,
        String mobileHash,
        String ipHash,
        String deviceHash
) {
    @Override
    public String toString() {
        return "SendLimitKeys[redacted]";
    }
}
