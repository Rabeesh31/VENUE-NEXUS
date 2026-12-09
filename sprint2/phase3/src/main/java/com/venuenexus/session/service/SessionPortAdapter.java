package com.venuenexus.session.service;

import com.venuenexus.port.CustomerSessionPort;
import com.venuenexus.session.api.CreatePendingCommand;
import com.venuenexus.session.api.PendingSession;
import com.venuenexus.session.api.SessionService;
import com.venuenexus.session.api.SessionState;
import org.springframework.stereotype.Component;

import java.util.Objects;
import java.util.UUID;

/**
 * Adapter exposing {@link SessionService} to Phase 5 {@code otp} and {@code qr} modules
 * via {@link CustomerSessionPort}.
 */
@Component
public class SessionPortAdapter implements CustomerSessionPort {

    private final SessionService sessionService;

    public SessionPortAdapter(SessionService sessionService) {
        this.sessionService = Objects.requireNonNull(sessionService, "sessionService must not be null");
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
                command.maskedMobile()
        ));
        return new PendingSessionResult(
                pending.sessionId(),
                SessionState.PENDING_STAFF_CONFIRMATION.name(),
                pending.sessionCredential(),
                pending.expiresAt()
        );
    }

    @Override
    public int revokeByQrCredential(UUID tenantId, UUID qrCredentialId) {
        return sessionService.revokeByQrCredential(tenantId, qrCredentialId);
    }
}
