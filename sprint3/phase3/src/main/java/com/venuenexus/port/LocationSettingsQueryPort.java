package com.venuenexus.port;

import java.util.UUID;

/**
 * Read port exposing location-scoped operational settings needed by Session auto-logout
 * without tight coupling across modules.
 */
public interface LocationSettingsQueryPort {

    String TRIGGER_TRANSACTION_COMPLETE = "TRANSACTION_COMPLETE";
    String TRIGGER_ORDER_PLACED = "ORDER_PLACED";

    /**
     * Returns configured {@code auto_logout_trigger} for the location, defaulting to
     * {@code TRANSACTION_COMPLETE} when no row exists.
     */
    String getAutoLogoutTrigger(UUID tenantId, UUID locationId);
}
