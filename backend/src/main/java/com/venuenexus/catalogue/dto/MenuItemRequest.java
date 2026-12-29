package com.venuenexus.catalogue.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** Tenant and venue ownership are always taken from authenticated scope and route data. */
public record MenuItemRequest(
        UUID departmentId,
        @NotBlank @Size(max = 120) String name,
        @Size(max = 500) String description,
        @NotNull @DecimalMin("0.00") BigDecimal price,
        @NotBlank @Size(max = 40) String category,
        @NotBlank @Size(max = 40) String department,
        List<String> dietaryTags,
        Boolean available,
        Integer sortOrder
) { }
