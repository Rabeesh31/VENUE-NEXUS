package com.venuenexus.session.api;

import java.util.Arrays;
import java.util.Objects;
import java.util.UUID;

/**
 * Command for creating a new customer session after OTP verification.
 */
public record CreatePendingCommand(
        UUID tenantId,
        UUID venueId,
        UUID resourceId,
        UUID qrCredentialId,
        UUID otpChallengeId,
        String mobileHash,
        byte[] mobileEnc,
        String maskedMobile
) {
    public CreatePendingCommand {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(venueId, "venueId must not be null");
        Objects.requireNonNull(resourceId, "resourceId must not be null");
        if (mobileHash == null || mobileHash.isBlank()) {
            throw new IllegalArgumentException("mobileHash must not be blank");
        }
        mobileEnc = mobileEnc != null ? Arrays.copyOf(mobileEnc, mobileEnc.length) : null;
    }

    public CreatePendingCommand(
            UUID tenantId,
            UUID venueId,
            UUID resourceId,
            String mobileHash,
            String maskedMobile
    ) {
        this(tenantId, venueId, resourceId, null, null, mobileHash, null, maskedMobile);
    }

    @Override
    public byte[] mobileEnc() {
        return mobileEnc != null ? Arrays.copyOf(mobileEnc, mobileEnc.length) : null;
    }
}
