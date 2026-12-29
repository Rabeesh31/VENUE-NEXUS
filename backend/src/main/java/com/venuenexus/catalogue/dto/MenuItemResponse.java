package com.venuenexus.catalogue.dto;

import com.venuenexus.catalogue.entity.MenuItem;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.UUID;

public record MenuItemResponse(UUID id, UUID venueId, String name, String description,
                               BigDecimal price, String currency, String category,
                               String department, List<String> dietaryTags,
                               boolean available, int sortOrder) {
    public static MenuItemResponse from(MenuItem item) {
        BigDecimal price = BigDecimal.valueOf(item.getPricePaise(), 2).setScale(2, RoundingMode.UNNECESSARY);
        return new MenuItemResponse(item.getId(), item.getVenueId(), item.getName(), item.getDescription(),
                price, item.getCurrency(), item.getCategory(), item.getDepartment(),
                List.copyOf(item.getDietaryTags()), item.isAvailable(), item.getSortOrder());
    }
}
