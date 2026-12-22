package com.venuenexus.catalogue.controller;

import com.venuenexus.catalogue.dto.MenuItemRequest;
import com.venuenexus.catalogue.dto.MenuItemResponse;
import com.venuenexus.catalogue.service.CatalogueService;
import com.venuenexus.common.context.AuthContext;
import com.venuenexus.common.context.RequestContextResolver;
import com.venuenexus.common.pagination.PageParams;
import com.venuenexus.common.pagination.PageResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.web.bind.annotation.*;

import java.util.Set;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/staff/venues/{venueId}/menu-items")
public class StaffCatalogueController {
    private static final Set<String> SORT_FIELDS = Set.of("name", "category", "department", "sortOrder", "pricePaise", "createdAt");

    private final CatalogueService service;
    private final RequestContextResolver contexts;

    @PostMapping
    public MenuItemResponse create(@PathVariable UUID venueId, @Valid @RequestBody MenuItemRequest request,
                                   HttpServletRequest servletRequest) {
        AuthContext auth = contexts.resolveStaffContext(servletRequest);
        auth.requireVenueAccess(venueId);
        return service.create(auth.tenantId(), venueId, request);
    }

    @GetMapping
    public PageResponse<MenuItemResponse> list(@PathVariable UUID venueId,
                                                @RequestParam(required = false) Integer page,
                                                @RequestParam(required = false) Integer size,
                                                @RequestParam(required = false) String sort,
                                                HttpServletRequest servletRequest) {
        AuthContext auth = contexts.resolveStaffContext(servletRequest);
        auth.requireVenueAccess(venueId);
        String[] sortParts = sort == null || sort.isBlank() ? new String[]{"sortOrder", "ASC"} : sort.split(",", 2);
        String sortBy = sortParts[0].trim();
        String direction = sortParts.length == 2 ? sortParts[1].trim() : "ASC";
        Pageable pageable = PageParams.of(page, size, sortBy, direction).toPageable(SORT_FIELDS);
        return service.staffMenu(auth.tenantId(), venueId, pageable);
    }

    @PutMapping("/{id}")
    public MenuItemResponse update(@PathVariable UUID venueId, @PathVariable UUID id,
                                   @Valid @RequestBody MenuItemRequest request, HttpServletRequest servletRequest) {
        AuthContext auth = contexts.resolveStaffContext(servletRequest);
        auth.requireVenueAccess(venueId);
        return service.update(auth.tenantId(), venueId, id, request);
    }

    @PatchMapping("/{id}/availability")
    public MenuItemResponse availability(@PathVariable UUID venueId, @PathVariable UUID id,
                                         @RequestParam boolean available, HttpServletRequest servletRequest) {
        AuthContext auth = contexts.resolveStaffContext(servletRequest);
        auth.requireVenueAccess(venueId);
        return service.availability(auth.tenantId(), venueId, id, available);
    }
}
