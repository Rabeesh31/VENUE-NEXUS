package com.venuenexus.port;

import java.util.UUID;

/**
 * Port for checking outstanding bill amount (in minor units / paise) for a session.
 * Replaced by Phase 4 / Sprint 3 billing module on merge.
 */
public interface SessionBillPort {

    long outstanding(UUID sessionId);
}
