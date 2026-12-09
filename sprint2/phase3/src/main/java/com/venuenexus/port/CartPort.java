package com.venuenexus.port;

import java.util.UUID;

/**
 * Port for clearing customer cart state when a session closes.
 * Aligned with Phase 4 {@code CartService.clear(tenantId, sessionId)}.
 */
public interface CartPort {

    void clear(UUID tenantId, UUID sessionId);
}
