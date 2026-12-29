package com.venuenexus.catalogue.service;

import com.venuenexus.catalogue.dto.MenuItemRequest;
import com.venuenexus.catalogue.dto.MenuItemResponse;
import com.venuenexus.catalogue.entity.MenuItem;
import com.venuenexus.catalogue.repository.MenuItemRepository;
import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.common.pagination.PageResponse;
import com.venuenexus.security.authz.ScopeEnforcer;
import com.venuenexus.security.context.CurrentStaff;
import com.venuenexus.security.context.ScopeContext;
import com.venuenexus.venue.entity.Department;
import com.venuenexus.venue.entity.Location;
import com.venuenexus.venue.repository.DepartmentRepository;
import com.venuenexus.venue.repository.LocationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CatalogueService {

    private final MenuItemRepository menuItems;
    private final LocationRepository locations;
    private final DepartmentRepository departments;
    private final ScopeEnforcer scopeEnforcer;

    @Transactional
    public MenuItemResponse create(UUID tenantId, UUID venueId, MenuItemRequest request) {
        Location venue = requireVenue(tenantId, venueId);
        verifyDepartment(tenantId, venueId, request.departmentId());
        requireCatalogueManager();
        String name = request.name().trim();
        if (menuItems.findByTenantIdAndVenueIdAndNameIgnoreCase(tenantId, venueId, name).isPresent()) {
            throw new ApiException(ErrorCode.CONFLICT_DUPLICATE, "Menu item name already exists in venue");
        }
        MenuItem item = MenuItem.builder()
                .tenantId(tenantId)
                .venueId(venueId)
                .departmentId(request.departmentId())
                .name(name)
                .description(request.description())
                .pricePaise(toPaise(request.price()))
                .currency(venue.getCurrency())
                .category(request.category().trim())
                .department(request.department().trim())
                .dietaryTags(copyTags(request.dietaryTags()))
                .available(request.available() == null || request.available())
                .sortOrder(request.sortOrder() == null ? 0 : request.sortOrder())
                .build();
        return MenuItemResponse.from(menuItems.save(item));
    }

    @Transactional
    public MenuItemResponse update(UUID tenantId, UUID venueId, UUID id, MenuItemRequest request) {
        requireVenue(tenantId, venueId);
        requireCatalogueManager();
        verifyDepartment(tenantId, venueId, request.departmentId());
        MenuItem item = menuItems.findByTenantIdAndVenueIdAndId(tenantId, venueId, id)
                .orElseThrow(() -> notFound("Menu item not found"));
        String name = request.name().trim();
        menuItems.findByTenantIdAndVenueIdAndNameIgnoreCase(tenantId, venueId, name)
                .filter(existing -> !existing.getId().equals(id))
                .ifPresent(existing -> { throw new ApiException(ErrorCode.CONFLICT_DUPLICATE,
                        "Menu item name already exists in venue"); });
        item.setDepartmentId(request.departmentId());
        item.setName(name);
        item.setDescription(request.description());
        item.setPricePaise(toPaise(request.price()));
        item.setCategory(request.category().trim());
        item.setDepartment(request.department().trim());
        item.setDietaryTags(copyTags(request.dietaryTags()));
        if (request.available() != null) item.setAvailable(request.available());
        if (request.sortOrder() != null) item.setSortOrder(request.sortOrder());
        return MenuItemResponse.from(menuItems.save(item));
    }

    @Transactional
    public MenuItemResponse setAvailability(UUID tenantId, UUID venueId, UUID id, boolean available) {
        requireVenue(tenantId, venueId);
        requireCatalogueManager();
        MenuItem item = menuItems.findByTenantIdAndVenueIdAndId(tenantId, venueId, id)
                .orElseThrow(() -> notFound("Menu item not found"));
        item.setAvailable(available);
        return MenuItemResponse.from(menuItems.save(item));
    }

    @Transactional(readOnly = true)
    public PageResponse<MenuItemResponse> list(UUID tenantId, UUID venueId, Pageable pageable) {
        requireVenue(tenantId, venueId);
        Page<MenuItemResponse> page = menuItems.findByTenantIdAndVenueId(tenantId, venueId, pageable)
                .map(MenuItemResponse::from);
        return PageResponse.from(page);
    }

    private Location requireVenue(UUID tenantId, UUID venueId) {
        if (tenantId == null || venueId == null) throw notFound("Venue not found");
        Location venue = locations.findByTenantIdAndId(tenantId, venueId)
                .orElseThrow(() -> notFound("Venue not found"));
        scopeEnforcer.assertCanAccess(venue.getOrganisationId(), venue.getId());
        return venue;
    }

    private void verifyDepartment(UUID tenantId, UUID venueId, UUID departmentId) {
        if (departmentId == null) return;
        Department department = departments.findByTenantIdAndId(tenantId, departmentId)
                .orElseThrow(() -> notFound("Department not found"));
        if (!venueId.equals(department.getLocationId())) throw notFound("Department not found");
    }

    private void requireCatalogueManager() {
        CurrentStaff staff = CurrentStaff.require();
        ScopeContext scope = ScopeContext.require();
        if (staff.role() != scope.role()
                || (staff.role() != com.venuenexus.security.StaffRole.TENANT_ADMIN
                && staff.role() != com.venuenexus.security.StaffRole.VENUE_MANAGER
                && staff.role() != com.venuenexus.security.StaffRole.SUPERVISOR)) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "Staff role cannot manage the menu catalogue");
        }
    }

    private static long toPaise(BigDecimal price) {
        try {
            return price.setScale(2, RoundingMode.UNNECESSARY).movePointRight(2).longValueExact();
        } catch (ArithmeticException exception) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Price must be a non-negative amount with at most two decimals");
        }
    }

    private static List<String> copyTags(List<String> tags) {
        return tags == null ? new ArrayList<>() : new ArrayList<>(tags);
    }

    private static ApiException notFound(String message) {
        return new ApiException(ErrorCode.RESOURCE_NOT_FOUND, message);
    }
}
