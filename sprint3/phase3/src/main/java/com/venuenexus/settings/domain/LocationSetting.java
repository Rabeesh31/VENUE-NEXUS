package com.venuenexus.settings.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.util.Objects;
import java.util.UUID;

/**
 * Entity mapped to V015 {@code location_setting}.
 */
@Entity
@Table(name = "location_setting")
@IdClass(LocationSettingId.class)
public class LocationSetting {

    @Id
    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Id
    @Column(name = "location_id", nullable = false)
    private UUID locationId;

    @Column(name = "payment_mode", nullable = false, length = 20)
    private String paymentMode = "PAY_ANY_TIME";

    @Column(name = "offline_settlement_enabled", nullable = false)
    private boolean offlineSettlementEnabled = false;

    @Column(name = "auto_logout_trigger", nullable = false, length = 24)
    private String autoLogoutTrigger = "TRANSACTION_COMPLETE";

    @Column(name = "refund_window_days", nullable = false)
    private int refundWindowDays = 7;

    @Column(name = "order_cutoff_rule", nullable = false, length = 24)
    private String orderCutoffRule = "UNTIL_ACCEPTED";

    protected LocationSetting() {
    }

    public LocationSetting(UUID tenantId, UUID locationId) {
        this.tenantId = Objects.requireNonNull(tenantId);
        this.locationId = Objects.requireNonNull(locationId);
    }

    public void update(
            boolean offlineSettlementEnabled,
            int refundWindowDays,
            String autoLogoutTrigger,
            String orderCutoffRule
    ) {
        this.paymentMode = "PAY_ANY_TIME";
        this.offlineSettlementEnabled = offlineSettlementEnabled;
        this.refundWindowDays = refundWindowDays;
        this.autoLogoutTrigger = Objects.requireNonNull(autoLogoutTrigger);
        this.orderCutoffRule = Objects.requireNonNull(orderCutoffRule);
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public UUID getLocationId() {
        return locationId;
    }

    public String getPaymentMode() {
        return paymentMode;
    }

    public boolean isOfflineSettlementEnabled() {
        return offlineSettlementEnabled;
    }

    public String getAutoLogoutTrigger() {
        return autoLogoutTrigger;
    }

    public int getRefundWindowDays() {
        return refundWindowDays;
    }

    public String getOrderCutoffRule() {
        return orderCutoffRule;
    }
}
