package com.venuenexus.port;

import java.util.UUID;

/**
 * Port for checking outstanding bill amount (in minor units / paise) for a session.
 */
public interface SessionBillPort {

    long outstanding(UUID tenantId, UUID sessionId);
}
