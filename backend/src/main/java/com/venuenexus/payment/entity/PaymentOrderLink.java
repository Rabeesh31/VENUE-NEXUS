package com.venuenexus.payment.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.venuenexus.common.util.MoneyUtils;
import com.venuenexus.order.entity.CustomerOrder;
import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Allocates a {@link Payment} across the unpaid {@link CustomerOrder} rows it settles.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "payment_order_link")
public class PaymentOrderLink {

    @NotNull
    @EmbeddedId
    private PaymentOrderLinkId id;

    @NotNull
    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "payment_id", insertable = false, updatable = false)
    private Payment payment;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id", insertable = false, updatable = false)
    private CustomerOrder order;

    @NotNull
    @Min(1)
    @Column(name = "amount_paise", nullable = false)
    private Long amountPaise;

    @Transient
    public BigDecimal getAmount() {
        return amountPaise == null ? BigDecimal.ZERO : MoneyUtils.paiseToBigDecimal(amountPaise);
    }
}
