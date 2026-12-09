package com.venuenexus.port;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Decoupled port allowing Phase 5 {@code otp} and {@code qr} modules to create pending sessions
 * and revoke sessions by QR credential without cyclic dependencies.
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
            String maskedMobile
    ) {
        public CreateSessionCommand {
            Objects.requireNonNull(tenantId, "tenantId must not be null");
            Objects.requireNonNull(venueId, "venueId must not be null");
            Objects.requireNonNull(resourceId, "resourceId must not be null");
            if (mobileHash == null || mobileHash.isBlank()) {
                throw new IllegalArgumentException("mobileHash must not be blank");
            }
            if (maskedMobile == null || maskedMobile.isBlank()) {
                throw new IllegalArgumentException("maskedMobile must not be blank");
            }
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
