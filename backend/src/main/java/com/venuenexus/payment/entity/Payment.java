package com.venuenexus.payment.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.venuenexus.common.entity.BaseAuditableEntity;
import com.venuenexus.common.util.MoneyUtils;
import com.venuenexus.identity.entity.AppUser;
import com.venuenexus.session.entity.CustomerSession;
import com.venuenexus.venue.entity.Location;
import com.venuenexus.venue.entity.Tenant;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

/**
 * Payment record bound to a {@link CustomerSession}.
 * Enforces {@code UNIQUE (session_id, idempotency_key)} and partial unique index
 * {@code uq_open_payment_per_session} ensuring at most one open payment per session.
 * Uses {@link Version} for optimistic locking.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(
    name = "payment",
    uniqueConstraints = {
        @UniqueConstraint(name = "uq_payment_session_idempotency", columnNames = {"session_id", "idempotency_key"}),
        @UniqueConstraint(name = "uq_payment_provider_payment_id", columnNames = {"provider", "provider_payment_id"})
    }
)
public class Payment extends BaseAuditableEntity {

    @NotNull
    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tenant_id", insertable = false, updatable = false)
    private Tenant tenant;

    @NotNull
    @Column(name = "venue_id", nullable = false)
    private UUID venueId;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "venue_id", insertable = false, updatable = false)
    private Location venue;

    @NotNull
    @Column(name = "session_id", nullable = false)
    private UUID sessionId;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "session_id", insertable = false, updatable = false)
    private CustomerSession session;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "provider", nullable = false, length = 16)
    private PaymentProviderType provider;

    @Column(name = "provider_order_id", length = 64)
    private String providerOrderId;

    @Column(name = "provider_payment_id", length = 64)
    private String providerPaymentId;

    @NotNull
    @Min(1)
    @Column(name = "amount_paise", nullable = false)
    private Long amountPaise;

    @Builder.Default
    @NotBlank
    @Column(name = "currency", nullable = false, length = 3)
    private String currency = "INR";

    @Builder.Default
    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private PaymentStatus status = PaymentStatus.CREATED;

    @Builder.Default
    @NotNull
    @Min(0)
    @Column(name = "refunded_paise", nullable = false)
    private Long refundedPaise = 0L;

    @Enumerated(EnumType.STRING)
    @Column(name = "method", length = 16)
    private PaymentMethod method;

    @Column(name = "offline_reference", length = 80)
    private String offlineReference;

    @Column(name = "offline_reason", length = 200)
    private String offlineReason;

    @Column(name = "settled_by")
    private UUID settledBy;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "settled_by", insertable = false, updatable = false)
    private AppUser settledByUser;

    @Builder.Default
    @Column(name = "needs_review", nullable = false)
    private boolean needsReview = false;

    @Column(name = "review_note", length = 200)
    private String reviewNote;

    @NotBlank
    @Column(name = "idempotency_key", nullable = false, length = 64)
    private String idempotencyKey;

    @Column(name = "checkout_started_at")
    private OffsetDateTime checkoutStartedAt;

    @Column(name = "status_changed_at", nullable = false)
    private OffsetDateTime statusChangedAt;

    @Column(name = "paid_at")
    private OffsetDateTime paidAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @PrePersist
    protected void ensurePaymentDefaults() {
        super.onCreate();
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        if (this.status == null) {
            this.status = PaymentStatus.CREATED;
        }
        if (this.refundedPaise == null) {
            this.refundedPaise = 0L;
        }
        if (this.statusChangedAt == null) {
            this.statusChangedAt = now;
        }
    }

    @Transient
    public BigDecimal getAmount() {
        return amountPaise == null ? BigDecimal.ZERO : MoneyUtils.paiseToBigDecimal(amountPaise);
    }

    @Transient
    public BigDecimal getRefundedAmount() {
        return refundedPaise == null ? BigDecimal.ZERO : MoneyUtils.paiseToBigDecimal(refundedPaise);
    }
}
