package com.venuenexus.catalogue.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.venuenexus.common.entity.BaseAuditableEntity;
import com.venuenexus.common.util.MoneyUtils;
import com.venuenexus.venue.entity.Department;
import com.venuenexus.venue.entity.Location;
import com.venuenexus.venue.entity.Tenant;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import jakarta.persistence.UniqueConstraint;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Venue-scoped menu catalogue item.
 * Prices are stored in exact integer minor units ({@code pricePaise}) and exposed
 * via {@link BigDecimal} helpers without floating-point arithmetic.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(
    name = "menu_item",
    uniqueConstraints = {
        @UniqueConstraint(name = "uq_menu_item_tenant_venue_name", columnNames = {"tenant_id", "venue_id", "name"})
    }
)
public class MenuItem extends BaseAuditableEntity {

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

    @Column(name = "department_id")
    private UUID departmentId;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "department_id", insertable = false, updatable = false)
    private Department departmentEntity;

    @NotBlank
    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "description", length = 500)
    private String description;

    @NotNull
    @Min(0)
    @Column(name = "price_paise", nullable = false)
    private Long pricePaise;

    @Builder.Default
    @NotBlank
    @Column(name = "currency", nullable = false, length = 3)
    private String currency = "INR";

    @NotBlank
    @Column(name = "category", nullable = false, length = 40)
    private String category;

    @NotBlank
    @Column(name = "department", nullable = false, length = 40)
    private String department;

    @Builder.Default
    @NotNull
    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "dietary_tags", nullable = false, columnDefinition = "text array")
    private List<String> dietaryTags = new ArrayList<>();

    @Builder.Default
    @Column(name = "available", nullable = false)
    private boolean available = true;

    @Builder.Default
    @Column(name = "sort_order", nullable = false)
    private int sortOrder = 0;

    @Transient
    public BigDecimal getPrice() {
        return pricePaise == null ? BigDecimal.ZERO : MoneyUtils.paiseToBigDecimal(pricePaise);
    }

    public void setPrice(BigDecimal price) {
        this.pricePaise = MoneyUtils.bigDecimalToPaise(price);
    }
}
