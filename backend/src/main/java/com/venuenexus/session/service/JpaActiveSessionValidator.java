package com.venuenexus.session.service;

import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.session.config.SessionProperties;
import com.venuenexus.session.entity.CustomerSession;
import com.venuenexus.session.entity.SessionState;
import com.venuenexus.session.repository.CustomerSessionRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

/**
 * Read-only tenant-scoped session checks for commerce modules.
 */
@Component
public class JpaActiveSessionValidator implements ActiveSessionValidator {

    private final CustomerSessionRepository sessions;
    private final SessionProperties properties;
    private final Clock clock;

    public JpaActiveSessionValidator(
            CustomerSessionRepository sessions,
            SessionProperties properties,
            Clock clock) {
        this.sessions = sessions;
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public CustomerSessionView requireActiveSession(UUID tenantId, UUID sessionId) {
        CustomerSession session = requireOwnedSessionEntity(tenantId, sessionId);
        OffsetDateTime now = OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        if (session.getState() != SessionState.ACTIVE) {
            throw new ApiException(ErrorCode.SESSION_NOT_ACTIVE);
        }
        if (session.getExpiresAt() == null || !now.isBefore(session.getExpiresAt())
                || session.getLastActivityAt() == null
                || !now.isBefore(session.getLastActivityAt().plusMinutes(properties.getIdleTimeoutMinutes()))) {
            throw new ApiException(ErrorCode.SESSION_EXPIRED);
        }
        return CustomerSessionView.from(session);
    }

    @Override
    @Transactional(readOnly = true)
    public CustomerSessionView requireOwnedSession(UUID tenantId, UUID sessionId) {
        return CustomerSessionView.from(requireOwnedSessionEntity(tenantId, sessionId));
    }

    private CustomerSession requireOwnedSessionEntity(UUID tenantId, UUID sessionId) {
        if (tenantId == null || sessionId == null) {
            throw new ApiException(ErrorCode.SESSION_NOT_FOUND);
        }
        return sessions.findByTenantIdAndId(tenantId, sessionId)
                .orElseThrow(() -> new ApiException(ErrorCode.SESSION_NOT_FOUND));
    }
}
