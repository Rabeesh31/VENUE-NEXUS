package com.venuenexus.order.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.venuenexus.common.entity.BaseAuditableEntity;
import com.venuenexus.common.util.MoneyUtils;
import com.venuenexus.session.entity.CustomerSession;
import com.venuenexus.venue.entity.Location;
import com.venuenexus.venue.entity.Tenant;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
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
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Idempotent customer order bound to a {@link CustomerSession}.
 * Enforces {@code UNIQUE (session_id, idempotency_key)} so duplicate submissions
 * never create duplicate orders.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(
    name = "customer_order",
    uniqueConstraints = {
        @UniqueConstraint(name = "uq_customer_order_session_idempotency", columnNames = {"session_id", "idempotency_key"})
    }
)
public class CustomerOrder extends BaseAuditableEntity {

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

    @Column(name = "order_number", length = 32)
    private String orderNumber;

    @Builder.Default
    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 24)
    private OrderStatus status = OrderStatus.PLACED;

    @NotNull
    @Min(0)
    @Column(name = "total_paise", nullable = false)
    private Long totalPaise;

    @Builder.Default
    @NotBlank
    @Column(name = "currency", nullable = false, length = 3)
    private String currency = "INR";

    @NotBlank
    @Column(name = "idempotency_key", nullable = false, length = 64)
    private String idempotencyKey;

    @Column(name = "placed_at", nullable = false)
    private OffsetDateTime placedAt;

    @Column(name = "status_changed_at", nullable = false)
    private OffsetDateTime statusChangedAt;

    @Column(name = "cancel_reason", length = 200)
    private String cancelReason;

    @Column(name = "rejected_reason", length = 200)
    private String rejectedReason;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Builder.Default
    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<OrderItem> items = new ArrayList<>();

    @PrePersist
    protected void ensurePlacedDefaults() {
        super.onCreate();
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        if (this.placedAt == null) {
            this.placedAt = now;
        }
        if (this.statusChangedAt == null) {
            this.statusChangedAt = this.placedAt;
        }
        if (this.status == null) {
            this.status = OrderStatus.PLACED;
        }
    }

    @Transient
    public BigDecimal getTotal() {
        return totalPaise == null ? BigDecimal.ZERO : MoneyUtils.paiseToBigDecimal(totalPaise);
    }
}
