package com.venuenexus.session.service;

import java.util.UUID;

public interface ActiveSessionValidator {
    CustomerSessionView requireActiveSession(UUID tenantId, UUID sessionId);

    CustomerSessionView requireOwnedSession(UUID tenantId, UUID sessionId);
}
