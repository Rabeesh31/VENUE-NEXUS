package com.venuenexus.session.api;

import java.util.Objects;
import java.util.UUID;

/**
 * Command to open a pending customer session after OTP verification.
 */
public record CreatePendingCommand(
        UUID tenantId,
        UUID venueId,
        UUID resourceId,
        UUID qrCredentialId,
        UUID otpChallengeId,
        String mobileHash,
        String maskedMobile
) {
    public CreatePendingCommand {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(venueId, "venueId must not be null");
        Objects.requireNonNull(resourceId, "resourceId must not be null");
        if (mobileHash == null || mobileHash.length() != 64) {
            throw new IllegalArgumentException("mobileHash must be a 64-character SHA-256 hex digest");
        }
        if (maskedMobile == null || maskedMobile.isBlank()) {
            throw new IllegalArgumentException("maskedMobile must not be blank");
        }
    }

    public CreatePendingCommand(
            UUID tenantId,
            UUID venueId,
            UUID resourceId,
            String mobileHash,
            String maskedMobile
    ) {
        this(tenantId, venueId, resourceId, null, null, mobileHash, maskedMobile);
    }
}
