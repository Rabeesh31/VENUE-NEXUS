package com.venuenexus.catalogue.service;

import com.venuenexus.catalogue.dto.MenuItemRequest;
import com.venuenexus.catalogue.entity.MenuItem;
import com.venuenexus.catalogue.repository.MenuItemRepository;
import com.venuenexus.common.error.ApiException;
import com.venuenexus.security.StaffRole;
import com.venuenexus.security.authz.ScopeEnforcer;
import com.venuenexus.security.authz.ScopeEnforcerImpl;
import com.venuenexus.security.context.CurrentStaff;
import com.venuenexus.security.context.ScopeContext;
import com.venuenexus.venue.entity.Location;
import com.venuenexus.venue.repository.DepartmentRepository;
import com.venuenexus.venue.repository.LocationRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CatalogueServiceTest {

    private final MenuItemRepository menuItems = mock(MenuItemRepository.class);
    private final LocationRepository locations = mock(LocationRepository.class);
    private final DepartmentRepository departments = mock(DepartmentRepository.class);
    private final ScopeEnforcer scopeEnforcer = mock(ScopeEnforcer.class);
    private final CatalogueService service = new CatalogueService(menuItems, locations, departments, scopeEnforcer);

    @AfterEach
    void clearContexts() {
        CurrentStaff.clear();
        ScopeContext.clear();
    }

    @Test
    void venueLookupIsTenantScopedAndForeignTenantIsHidden() {
        UUID tenantId = UUID.randomUUID();
        UUID venueId = UUID.randomUUID();
        CurrentStaff.set(staff(tenantId, StaffRole.VENUE_MANAGER));
        ScopeContext.set(scope(tenantId, StaffRole.VENUE_MANAGER));
        when(locations.findByTenantIdAndId(tenantId, venueId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.create(tenantId, venueId, request(null)))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("Venue not found");
        verify(menuItems, never()).save(any());
        verify(scopeEnforcer, never()).assertCanAccess(any(), any());
    }

    @Test
    void locationScopeIsCheckedBeforeCatalogueWrites() {
        UUID tenantId = UUID.randomUUID();
        UUID venueId = UUID.randomUUID();
        UUID organisationId = UUID.randomUUID();
        UUID otherVenueId = UUID.randomUUID();
        CurrentStaff.set(new CurrentStaff(UUID.randomUUID(), StaffRole.VENUE_MANAGER, tenantId,
                organisationId, otherVenueId, null, "jwt-jti"));
        ScopeContext.set(new ScopeContext(StaffRole.VENUE_MANAGER, tenantId,
                organisationId, otherVenueId, null));
        when(locations.findByTenantIdAndId(tenantId, venueId)).thenReturn(Optional.of(location(tenantId, organisationId, venueId)));
        CatalogueService securedService = new CatalogueService(menuItems, locations, departments,
                new ScopeEnforcerImpl(null));

        assertThatThrownBy(() -> securedService.create(tenantId, venueId, request(null)))
                .isInstanceOf(ApiException.class);
        verify(menuItems, never()).save(any());
    }

    @Test
    void ordinaryStaffCannotMutateCatalogue() {
        UUID tenantId = UUID.randomUUID();
        UUID venueId = UUID.randomUUID();
        UUID organisationId = UUID.randomUUID();
        CurrentStaff.set(new CurrentStaff(UUID.randomUUID(), StaffRole.STAFF, tenantId,
                organisationId, venueId, null, "jwt-jti"));
        ScopeContext.set(new ScopeContext(StaffRole.STAFF, tenantId, organisationId, venueId, null));
        when(locations.findByTenantIdAndId(tenantId, venueId))
                .thenReturn(Optional.of(location(tenantId, organisationId, venueId)));

        assertThatThrownBy(() -> service.create(tenantId, venueId, request(null)))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("cannot manage");
        verify(menuItems, never()).save(any());
    }

    @Test
    void createStoresMinorUnitsAndListsWithinTenantAndVenue() {
        UUID tenantId = UUID.randomUUID();
        UUID venueId = UUID.randomUUID();
        UUID organisationId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();
        CurrentStaff.set(new CurrentStaff(UUID.randomUUID(), StaffRole.VENUE_MANAGER, tenantId,
                organisationId, venueId, null, "jwt-jti"));
        ScopeContext.set(new ScopeContext(StaffRole.VENUE_MANAGER, tenantId,
                organisationId, venueId, null));
        Location location = location(tenantId, organisationId, venueId);
        location.setCurrency("INR");
        when(locations.findByTenantIdAndId(tenantId, venueId)).thenReturn(Optional.of(location));
        when(menuItems.findByTenantIdAndVenueIdAndNameIgnoreCase(tenantId, venueId, "Masala Chai"))
                .thenReturn(Optional.empty());
        when(menuItems.save(any(MenuItem.class))).thenAnswer(invocation -> {
            MenuItem item = invocation.getArgument(0);
            item.setId(itemId);
            return item;
        });
        when(menuItems.findByTenantIdAndVenueId(tenantId, venueId, PageRequest.of(0, 10)))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 10), 0));

        var created = service.create(tenantId, venueId, request(null));
        var page = service.list(tenantId, venueId, PageRequest.of(0, 10));

        assertThat(created.id()).isEqualTo(itemId);
        assertThat(created.price()).isEqualByComparingTo("45.50");
        assertThat(page.items()).isEmpty();
        verify(menuItems).findByTenantIdAndVenueId(tenantId, venueId, PageRequest.of(0, 10));
        verify(scopeEnforcer, org.mockito.Mockito.times(2)).assertCanAccess(organisationId, venueId);
    }

    private static CurrentStaff staff(UUID tenantId, StaffRole role) {
        return new CurrentStaff(UUID.randomUUID(), role, tenantId, null, null, null, "jwt-jti");
    }

    private static ScopeContext scope(UUID tenantId, StaffRole role) {
        return new ScopeContext(role, tenantId, null, null, null);
    }

    private static Location location(UUID tenantId, UUID organisationId, UUID venueId) {
        Location location = new Location();
        location.setId(venueId);
        location.setTenantId(tenantId);
        location.setOrganisationId(organisationId);
        location.setName("Test venue");
        location.setCurrency("INR");
        return location;
    }

    private static MenuItemRequest request(UUID departmentId) {
        return new MenuItemRequest(departmentId, "Masala Chai", null, new BigDecimal("45.50"),
                "Beverages", "Kitchen", List.of("VEGETARIAN"), true, 0);
    }
}
