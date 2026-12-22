package com.venuenexus.port;

import java.util.UUID;

/**
 * Port for clearing a customer's server-side cart when a session ends.
 */
public interface CartPort {

    void clear(UUID tenantId, UUID sessionId);
}
