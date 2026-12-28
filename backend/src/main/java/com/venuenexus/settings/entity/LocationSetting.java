package com.venuenexus.settings.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.venuenexus.venue.entity.Location;
import com.venuenexus.venue.entity.Tenant;
import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

/**
 * Location-level operational configuration (payment mode, offline settlement,
 * automatic logout trigger, refund window, and order cutoff).
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "location_setting")
public class LocationSetting {

    @NotNull
    @EmbeddedId
    private LocationSettingId id;

    @Column(name = "tenant_id", insertable = false, updatable = false)
    private UUID tenantId;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tenant_id", insertable = false, updatable = false)
    private Tenant tenant;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "location_id", insertable = false, updatable = false)
    private Location location;

    @Builder.Default
    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "payment_mode", nullable = false, length = 20)
    private PaymentMode paymentMode = PaymentMode.PAY_ANY_TIME;

    @Builder.Default
    @Column(name = "offline_settlement_enabled", nullable = false)
    private boolean offlineSettlementEnabled = false;

    @Builder.Default
    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "auto_logout_trigger", nullable = false, length = 24)
    private AutoLogoutTrigger autoLogoutTrigger = AutoLogoutTrigger.TRANSACTION_COMPLETE;

    @Builder.Default
    @Min(0)
    @Max(90)
    @Column(name = "refund_window_days", nullable = false)
    private int refundWindowDays = 7;

    @Builder.Default
    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "order_cutoff_rule", nullable = false, length = 24)
    private OrderCutoffRule orderCutoffRule = OrderCutoffRule.UNTIL_ACCEPTED;

    @Builder.Default
    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "assignment_rule", nullable = false, length = 12)
    private AssignmentRule assignmentRule = AssignmentRule.LEAST_LOADED;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @PrePersist
    @PreUpdate
    protected void onTouch() {
        this.updatedAt = OffsetDateTime.now(ZoneOffset.UTC);
    }
}
