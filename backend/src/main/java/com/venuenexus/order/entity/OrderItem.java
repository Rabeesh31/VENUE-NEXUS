package com.venuenexus.order.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.venuenexus.catalogue.entity.MenuItem;
import com.venuenexus.common.util.MoneyUtils;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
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
 * Snapshot line item inside a {@link CustomerOrder}.
 * {@code nameSnapshot} and {@code unitPricePaise} remain immutable even if {@link MenuItem} changes later.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "order_item")
public class OrderItem {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;

    @NotNull
    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @NotNull
    @Column(name = "order_id", nullable = false)
    private UUID orderId;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id", insertable = false, updatable = false)
    private CustomerOrder order;

    @NotNull
    @Column(name = "menu_item_id", nullable = false)
    private UUID menuItemId;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "menu_item_id", insertable = false, updatable = false)
    private MenuItem menuItem;

    @NotBlank
    @Column(name = "name_snapshot", nullable = false, length = 120)
    private String nameSnapshot;

    @NotNull
    @Min(0)
    @Column(name = "unit_price_paise", nullable = false)
    private Long unitPricePaise;

    @Min(1)
    @Column(name = "quantity", nullable = false)
    private int quantity;

    @NotNull
    @Min(0)
    @Column(name = "line_total_paise", nullable = false)
    private Long lineTotalPaise;

    @Column(name = "department_snapshot", length = 40)
    private String departmentSnapshot;

    @Column(name = "notes", length = 200)
    private String notes;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = OffsetDateTime.now(ZoneOffset.UTC);
        }
        if (this.lineTotalPaise == null && this.unitPricePaise != null && this.quantity > 0) {
            this.lineTotalPaise = MoneyUtils.multiplyPaise(this.unitPricePaise, this.quantity);
        }
    }

    @Transient
    public BigDecimal getUnitPrice() {
        return unitPricePaise == null ? BigDecimal.ZERO : MoneyUtils.paiseToBigDecimal(unitPricePaise);
    }

    @Transient
    public BigDecimal getLineTotal() {
        return lineTotalPaise == null ? BigDecimal.ZERO : MoneyUtils.paiseToBigDecimal(lineTotalPaise);
    }
}
