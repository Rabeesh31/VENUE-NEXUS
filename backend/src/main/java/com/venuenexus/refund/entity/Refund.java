package com.venuenexus.refund.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.venuenexus.common.entity.BaseAuditableEntity;
import com.venuenexus.common.util.MoneyUtils;
import com.venuenexus.identity.entity.AppUser;
import com.venuenexus.payment.entity.Payment;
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
 * Refund request and execution record.
 * Database CHECK constraint prevents self-approval ({@code decided_by <> requested_by}).
 * Optimistic locking enforced via {@link Version}.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(
    name = "refund",
    uniqueConstraints = {
        @UniqueConstraint(name = "uq_refund_idempotency_key", columnNames = {"idempotency_key"})
    }
)
public class Refund extends BaseAuditableEntity {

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
    @Column(name = "payment_id", nullable = false)
    private UUID paymentId;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "payment_id", insertable = false, updatable = false)
    private Payment payment;

    @NotNull
    @Min(1)
    @Column(name = "amount_paise", nullable = false)
    private Long amountPaise;

    @NotBlank
    @Column(name = "reason", nullable = false, length = 200)
    private String reason;

    @Builder.Default
    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private RefundStatus status = RefundStatus.REQUESTED;

    @NotNull
    @Column(name = "requested_by", nullable = false)
    private UUID requestedBy;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "requested_by", insertable = false, updatable = false)
    private AppUser requestedByUser;

    @Column(name = "decided_by")
    private UUID decidedBy;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "decided_by", insertable = false, updatable = false)
    private AppUser decidedByUser;

    @Column(name = "decision_note", length = 200)
    private String decisionNote;

    @Column(name = "provider_refund_id", length = 64)
    private String providerRefundId;

    @NotBlank
    @Column(name = "idempotency_key", nullable = false, length = 64)
    private String idempotencyKey;

    @Column(name = "requested_at", nullable = false)
    private OffsetDateTime requestedAt;

    @Column(name = "decided_at")
    private OffsetDateTime decidedAt;

    @Column(name = "completed_at")
    private OffsetDateTime completedAt;

    @Column(name = "workflow_id", length = 80)
    private String workflowId;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @PrePersist
    protected void ensureRefundDefaults() {
        super.onCreate();
        if (this.status == null) {
            this.status = RefundStatus.REQUESTED;
        }
        if (this.requestedAt == null) {
            this.requestedAt = OffsetDateTime.now(ZoneOffset.UTC);
        }
    }

    @Transient
    public BigDecimal getAmount() {
        return amountPaise == null ? BigDecimal.ZERO : MoneyUtils.paiseToBigDecimal(amountPaise);
    }
}
