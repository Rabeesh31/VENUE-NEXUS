package com.venuenexus.port;

import java.time.Instant;
import java.util.Arrays;
import java.util.Objects;
import java.util.UUID;

/**
 * Decoupled port allowing {@code otp} to create pending customer sessions through {@code session}
 * without introducing a compile-time module cycle with {@code CustomerSession.otpChallenge}.
 */
public interface CustomerSessionPort {

    PendingSessionResult createPending(CreateSessionCommand command);

    int revokeByQrCredential(UUID tenantId, UUID qrCredentialId);

    record CreateSessionCommand(
            UUID tenantId,
            UUID venueId,
            UUID resourceId,
            UUID qrCredentialId,
            UUID otpChallengeId,
            String mobileHash,
            byte[] mobileEnc,
            String maskedMobile
    ) {
        public CreateSessionCommand {
            Objects.requireNonNull(tenantId, "tenantId must not be null");
            Objects.requireNonNull(venueId, "venueId must not be null");
            Objects.requireNonNull(resourceId, "resourceId must not be null");
            if (mobileHash == null || mobileHash.isBlank()) {
                throw new IllegalArgumentException("mobileHash must not be blank");
            }
            mobileEnc = mobileEnc != null ? Arrays.copyOf(mobileEnc, mobileEnc.length) : null;
        }

        @Override
        public byte[] mobileEnc() {
            return mobileEnc != null ? Arrays.copyOf(mobileEnc, mobileEnc.length) : null;
        }
    }

    record PendingSessionResult(
            UUID sessionId,
            String sessionState,
            String sessionCredential,
            Instant expiresAt
    ) {
        @Override
        public String toString() {
            return "PendingSessionResult[sessionId=" + sessionId + ", sessionState=" + sessionState + "]";
        }
    }
}
