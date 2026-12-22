package com.venuenexus.session.service;

import com.venuenexus.session.api.CreatePendingCommand;
import com.venuenexus.session.api.CustomerSessionDetails;
import com.venuenexus.session.api.PendingSession;
import com.venuenexus.session.api.PendingActivationView;
import com.venuenexus.session.api.RejectReason;
import com.venuenexus.session.api.SessionView;
import com.venuenexus.session.api.StaffActor;
import java.util.Optional;
import java.util.List;
import java.util.UUID;

/**
 * Public contract for customer session lifecycle mutations.
 * Implementations are the sole writer of {@code customer_session.state}.
 */
public interface SessionService {

    PendingSession createPending(CreatePendingCommand cmd);

    SessionView confirm(UUID tenantId, UUID sessionId, StaffActor actor);

    SessionView reject(UUID tenantId, UUID sessionId, StaffActor actor, RejectReason reason);

    List<PendingActivationView> listPendingActivations(UUID tenantId, UUID venueId, StaffActor actor);

    SessionView endManual(UUID tenantId, UUID sessionId);

    /**
     * Ends an active session after full payment settlement (not exposed over HTTP).
     */
    SessionView endAfterPayment(UUID tenantId, UUID sessionId);

    /**
     * Revokes all non-terminal sessions attached to a QR credential (called when a QR is revoked or reissued).
     */
    int revokeByQrCredential(UUID tenantId, UUID qrCredentialId);

    /**
     * Revokes all non-terminal sessions attached to a physical resource.
     */
    int revokeByResource(UUID tenantId, UUID resourceId);

    Optional<SessionView> findSession(UUID tenantId, UUID sessionId);

    Optional<CustomerSessionDetails> findCustomerSession(UUID tenantId, UUID sessionId);
}
