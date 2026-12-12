package com.venuenexus.catalogue.controller;

import com.venuenexus.catalogue.dto.MenuItemRequest;
import com.venuenexus.catalogue.dto.MenuItemResponse;
import com.venuenexus.catalogue.service.CatalogueService;
import com.venuenexus.security.context.VerifiedRequestContextResolver;
import com.venuenexus.common.pagination.PageParams;
import com.venuenexus.common.pagination.PageResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestMapping;

import java.util.Set;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/staff/venues/{venueId}/menu-items")
public class StaffCatalogueController {

    private static final Set<String> SORT_FIELDS = Set.of("name", "category", "department", "sortOrder", "createdAt");

    private final CatalogueService catalogue;
    private final VerifiedRequestContextResolver contexts;

    @PostMapping
    @PreAuthorize("hasAnyRole('TENANT_ADMIN','VENUE_MANAGER','SUPERVISOR')")
    public MenuItemResponse create(@PathVariable UUID venueId, @Valid @RequestBody MenuItemRequest request,
                                   HttpServletRequest servletRequest) {
        var context = contexts.resolveStaffContext(servletRequest);
        return catalogue.create(context.tenantId(), venueId, request);
    }

    @GetMapping
    public PageResponse<MenuItemResponse> list(@PathVariable UUID venueId,
                                               @RequestParam(defaultValue = "0") Integer page,
                                               @RequestParam(defaultValue = "20") Integer size,
                                               @RequestParam(required = false) String sortBy,
                                               @RequestParam(defaultValue = "ASC") String sortDirection,
                                               HttpServletRequest servletRequest) {
        var context = contexts.resolveStaffContext(servletRequest);
        Pageable pageable = new PageParams(page, size, sortBy, sortDirection).toPageable(SORT_FIELDS);
        return catalogue.list(context.tenantId(), venueId, pageable);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('TENANT_ADMIN','VENUE_MANAGER','SUPERVISOR')")
    public MenuItemResponse update(@PathVariable UUID venueId, @PathVariable UUID id,
                                   @Valid @RequestBody MenuItemRequest request,
                                   HttpServletRequest servletRequest) {
        var context = contexts.resolveStaffContext(servletRequest);
        return catalogue.update(context.tenantId(), venueId, id, request);
    }

    @PatchMapping("/{id}/availability")
    @PreAuthorize("hasAnyRole('TENANT_ADMIN','VENUE_MANAGER','SUPERVISOR')")
    public MenuItemResponse availability(@PathVariable UUID venueId, @PathVariable UUID id,
                                         @RequestParam boolean available,
                                         HttpServletRequest servletRequest) {
        var context = contexts.resolveStaffContext(servletRequest);
        return catalogue.setAvailability(context.tenantId(), venueId, id, available);
    }
}
