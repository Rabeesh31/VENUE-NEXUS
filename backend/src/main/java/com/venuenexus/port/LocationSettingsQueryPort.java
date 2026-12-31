package com.venuenexus.port;

import java.util.UUID;

/**
 * Read port exposing location-scoped operational settings needed by session auto-logout
 * without tight coupling across modules.
 */
public interface LocationSettingsQueryPort {

    String TRIGGER_TRANSACTION_COMPLETE = "TRANSACTION_COMPLETE";
    String TRIGGER_ORDER_PLACED = "ORDER_PLACED";

    /**
     * Returns configured {@code auto_logout_trigger} for the location, defaulting to
     * {@code TRANSACTION_COMPLETE} when no row exists (V015 default).
     */
    String getAutoLogoutTrigger(UUID tenantId, UUID locationId);

    /**
     * Returns configured {@code offline_settlement_enabled} for the location (V015 default {@code false}).
     */
    default boolean isOfflineSettlementEnabled(UUID tenantId, UUID locationId) {
        return false;
    }

    /**
     * Returns configured {@code refund_window_days} for the location (V015 default {@code 7}).
     */
    default int getRefundWindowDays(UUID tenantId, UUID locationId) {
        return 7;
    }
}
