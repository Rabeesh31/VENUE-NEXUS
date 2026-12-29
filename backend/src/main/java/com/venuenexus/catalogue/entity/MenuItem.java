package com.venuenexus.catalogue.entity;

import com.venuenexus.common.entity.BaseAuditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Menu entry owned by one tenant and physical venue (the existing Location entity). */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "menu_item", uniqueConstraints = @UniqueConstraint(
        name = "uq_menu_item_tenant_venue_name", columnNames = {"tenant_id", "venue_id", "name"}))
public class MenuItem extends BaseAuditableEntity {

    @NotNull
    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @NotNull
    @Column(name = "venue_id", nullable = false, updatable = false)
    private UUID venueId;

    @Column(name = "department_id")
    private UUID departmentId;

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
    @Convert(converter = DietaryTagsConverter.class)
    @Column(name = "dietary_tags", nullable = false, columnDefinition = "text")
    private List<String> dietaryTags = new ArrayList<>();

    @Builder.Default
    @Column(name = "available", nullable = false)
    private boolean available = true;

    @Builder.Default
    @Column(name = "sort_order", nullable = false)
    private int sortOrder = 0;
}
