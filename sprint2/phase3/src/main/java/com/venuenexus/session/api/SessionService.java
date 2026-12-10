package com.venuenexus.session.api;

import java.util.Optional;
import java.util.UUID;

/**
 * Public contract for customer session lifecycle mutations.
 * Implementations are the sole writer of customer_session.state.
 */
public interface SessionService {

    PendingSession createPending(CreatePendingCommand cmd);

    SessionView confirm(UUID tenantId, UUID sessionId, StaffActor actor);

    SessionView reject(UUID tenantId, UUID sessionId, StaffActor actor, RejectReason reason);

    SessionView endManual(UUID tenantId, UUID sessionId);

    /**
     * Closes an active session after full payment settlement (not exposed over HTTP).
     */
    SessionView endAfterPayment(UUID tenantId, UUID sessionId);

    /**
     * Revokes all non-closed sessions attached to a QR credential (called by Phase 5 QR revoke/reissue).
     */
    int revokeByQrCredential(UUID tenantId, UUID qrCredentialId);

    /**
     * Revokes all non-closed sessions attached to a resource (called when a QR is revoked).
     */
    int revokeByResource(UUID tenantId, UUID resourceId);

    Optional<SessionView> findSession(UUID tenantId, UUID sessionId);
}
