package com.venuenexus.cart.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.venuenexus.catalogue.entity.MenuItem;
import com.venuenexus.common.entity.BaseAuditableEntity;
import com.venuenexus.common.util.MoneyUtils;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import jakarta.persistence.UniqueConstraint;
import jakarta.validation.constraints.Max;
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
 * Line item inside a {@link ServerSideCart}.
 * Quantity is constrained between 1 and 20 per TRD TR-2-5.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(
    name = "cart_item",
    uniqueConstraints = {
        @UniqueConstraint(name = "uq_cart_item_cart_menu_item", columnNames = {"cart_id", "menu_item_id"})
    }
)
public class CartItem extends BaseAuditableEntity {

    @NotNull
    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @NotNull
    @Column(name = "cart_id", nullable = false)
    private UUID cartId;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "cart_id", insertable = false, updatable = false)
    private ServerSideCart cart;

    @NotNull
    @Column(name = "menu_item_id", nullable = false)
    private UUID menuItemId;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "menu_item_id", insertable = false, updatable = false)
    private MenuItem menuItem;

    @Min(1)
    @Max(20)
    @Column(name = "quantity", nullable = false)
    private int quantity;

    @NotNull
    @Min(0)
    @Column(name = "unit_price_paise", nullable = false)
    private Long unitPricePaise;

    @NotNull
    @Min(0)
    @Column(name = "line_total_paise", nullable = false)
    private Long lineTotalPaise;

    @Column(name = "notes", length = 200)
    private String notes;

    @Transient
    public BigDecimal getUnitPrice() {
        return unitPricePaise == null ? BigDecimal.ZERO : MoneyUtils.paiseToBigDecimal(unitPricePaise);
    }

    @Transient
    public BigDecimal getLineTotal() {
        return lineTotalPaise == null ? BigDecimal.ZERO : MoneyUtils.paiseToBigDecimal(lineTotalPaise);
    }
}
