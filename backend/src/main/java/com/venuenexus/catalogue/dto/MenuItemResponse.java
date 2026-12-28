package com.venuenexus.catalogue.dto;
import com.venuenexus.catalogue.entity.MenuItem;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
public record MenuItemResponse(UUID id, UUID venueId, String name, String description,
 BigDecimal price, String currency, String category, String department, List<String> dietaryTags,
 boolean available, int sortOrder) {
 public static MenuItemResponse from(MenuItem m) { return new MenuItemResponse(m.getId(),m.getVenueId(),m.getName(),m.getDescription(),m.getPrice(),m.getCurrency(),m.getCategory(),m.getDepartment(),m.getDietaryTags(),m.isAvailable(),m.getSortOrder()); }
}
