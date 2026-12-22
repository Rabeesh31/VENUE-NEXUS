package com.venuenexus.session.service;

import com.venuenexus.port.CustomerSessionPort;
import com.venuenexus.session.api.CreatePendingCommand;
import com.venuenexus.session.api.PendingSession;
import com.venuenexus.session.entity.SessionState;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * Adapter exposing {@link SessionService#createPending} to external modules via {@link CustomerSessionPort}.
 */
@Component
public class SessionPortAdapter implements CustomerSessionPort {

    private final SessionService sessionService;

    public SessionPortAdapter(SessionService sessionService) {
        this.sessionService = Objects.requireNonNull(sessionService);
    }

    @Override
    public PendingSessionResult createPending(CreateSessionCommand command) {
        PendingSession pending = sessionService.createPending(new CreatePendingCommand(
                command.tenantId(),
                command.venueId(),
                command.resourceId(),
                command.qrCredentialId(),
                command.otpChallengeId(),
                command.mobileHash(),
                command.mobileEnc(),
                command.maskedMobile()));
        return new PendingSessionResult(
                pending.sessionId(),
                SessionState.PENDING_STAFF_CONFIRMATION.name(),
                pending.sessionCredential(),
                pending.expiresAt());
    }

    @Override
    public int revokeByQrCredential(java.util.UUID tenantId, java.util.UUID qrCredentialId) {
        return sessionService.revokeByQrCredential(tenantId, qrCredentialId);
    }
}
