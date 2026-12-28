package com.venuenexus.catalogue.service;

import com.venuenexus.catalogue.dto.MenuItemRequest;
import com.venuenexus.catalogue.dto.MenuItemResponse;
import com.venuenexus.catalogue.entity.MenuItem;
import com.venuenexus.catalogue.repository.MenuItemRepository;
import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.common.pagination.PageResponse;
import com.venuenexus.common.util.MoneyUtils;
import com.venuenexus.session.service.ActiveSessionValidator;
import com.venuenexus.venue.service.VenueService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class CatalogueService {

    private final MenuItemRepository repository;
    private final VenueService venues;
    private final ActiveSessionValidator sessions;

    public CatalogueService(
            MenuItemRepository repository,
            VenueService venues,
            ActiveSessionValidator sessions) {
        this.repository = repository;
        this.venues = venues;
        this.sessions = sessions;
    }

    @Transactional
    public MenuItemResponse create(UUID tenantId, UUID venueId, MenuItemRequest request) {
        venues.requireVenueOwnedByTenant(tenantId, venueId);
        if (request.departmentId() != null) {
            venues.requireDepartmentOwnedByVenue(tenantId, venueId, request.departmentId());
        }
        String name = request.name().trim();
        repository.findByTenantIdAndVenueIdAndName(tenantId, venueId, name)
                .ifPresent(existing -> {
                    throw new ApiException(ErrorCode.CONFLICT_DUPLICATE, "Menu item name already exists in venue.");
                });

        MenuItem item = MenuItem.builder()
                .tenantId(tenantId)
                .venueId(venueId)
                .departmentId(request.departmentId())
                .name(name)
                .description(request.description())
                .pricePaise(MoneyUtils.bigDecimalToPaise(request.price()))
                .currency("INR")
                .category(request.category().trim())
                .department(request.department().trim())
                .dietaryTags(request.dietaryTags() == null ? new ArrayList<>() : new ArrayList<>(request.dietaryTags()))
                .available(request.available() == null || request.available())
                .sortOrder(request.sortOrder() == null ? 0 : request.sortOrder())
                .build();
        return MenuItemResponse.from(repository.save(item));
    }

    @Transactional
    public MenuItemResponse update(UUID tenantId, UUID venueId, UUID id, MenuItemRequest request) {
        venues.requireVenueOwnedByTenant(tenantId, venueId);
        MenuItem item = repository.findByTenantIdAndVenueIdAndId(tenantId, venueId, id)
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Menu item not found."));
        if (request.departmentId() != null) {
            venues.requireDepartmentOwnedByVenue(tenantId, venueId, request.departmentId());
        }
        item.setDepartmentId(request.departmentId());
        item.setName(request.name().trim());
        item.setDescription(request.description());
        item.setPricePaise(MoneyUtils.bigDecimalToPaise(request.price()));
        item.setCategory(request.category().trim());
        item.setDepartment(request.department().trim());
        item.setDietaryTags(request.dietaryTags() == null ? new ArrayList<>() : new ArrayList<>(request.dietaryTags()));
        if (request.available() != null) {
            item.setAvailable(request.available());
        }
        if (request.sortOrder() != null) {
            item.setSortOrder(request.sortOrder());
        }
        return MenuItemResponse.from(repository.save(item));
    }

    @Transactional
    public MenuItemResponse availability(UUID tenantId, UUID venueId, UUID id, boolean available) {
        MenuItem item = repository.findByTenantIdAndVenueIdAndId(tenantId, venueId, id)
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Menu item not found."));
        item.setAvailable(available);
        return MenuItemResponse.from(item);
    }

    @Transactional(readOnly = true)
    public PageResponse<MenuItemResponse> staffMenu(UUID tenantId, UUID venueId, Pageable pageable) {
        venues.requireVenueOwnedByTenant(tenantId, venueId);
        Page<MenuItemResponse> page = repository.findByTenantIdAndVenueId(tenantId, venueId, pageable)
                .map(MenuItemResponse::from);
        return PageResponse.from(page);
    }

    @Transactional(readOnly = true)
    public Map<String, List<MenuItemResponse>> customerMenu(UUID tenantId, UUID venueId, UUID sessionId) {
        var session = sessions.requireActiveSession(tenantId, sessionId);
        if (!session.venueId().equals(venueId)) {
            throw new ApiException(ErrorCode.LOCATION_SCOPE_VIOLATION, "Customer session does not belong to the requested venue.");
        }
        venues.requireVenueOwnedByTenant(tenantId, venueId);
        return repository.findByTenantIdAndVenueIdAndAvailableTrueOrderByCategoryAscSortOrderAscNameAsc(tenantId, venueId)
                .stream()
                .map(MenuItemResponse::from)
                .collect(Collectors.groupingBy(
                        MenuItemResponse::category,
                        LinkedHashMap::new,
                        Collectors.toList()));
    }
}
