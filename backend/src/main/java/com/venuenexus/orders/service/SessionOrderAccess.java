package com.venuenexus.orders.service;

import com.venuenexus.security.RolePermissionMatrix;
import com.venuenexus.security.ScopeContext;
import com.venuenexus.security.StaffRole;
import com.venuenexus.security.context.CurrentStaff;
import com.venuenexus.session.repository.CustomerSessionRepository;
import com.venuenexus.session.service.CustomerSessionContext;
import com.venuenexus.venue.repository.LocationRepository;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Instant;
import java.util.*;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import static com.venuenexus.orders.service.Orders.*;

/** Consume only identities already verified by the session or staff filters. */
final class SessionOrderAccess implements OrderAccess {
    private final OrderStore store;
    private final CustomerSessionRepository sessions;
    private final LocationRepository locations;
    private final Supplier<String> selectedVenue;

    SessionOrderAccess(OrderStore store, CustomerSessionRepository sessions,
                       LocationRepository locations, Supplier<String> selectedVenue) {
        this.store = store;
        this.sessions = sessions;
        this.locations = locations;
        this.selectedVenue = selectedVenue;
    }

    @Override
    public Caller current() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) throw Failure.forbidden();
        Set<String> grants = auth.getAuthorities().stream().map(a -> a.getAuthority()).collect(Collectors.toSet());
        var customer = CustomerSessionContext.get().orElse(null);
        var staff = ScopeContext.get().orElse(null);
        var local = CurrentStaff.current().orElse(null);
        if (customer != null) {
            if (staff != null || local != null || !customer.sessionId().toString().equals(auth.getName())
                    || customer.expiresAt() == null || !customer.expiresAt().isAfter(Instant.now()))
                throw Failure.forbidden();
            boolean readOnly = customer.readOnly() || grants.contains("ROLE_ORDER_VIEW");
            if (readOnly ? !grants.contains("ROLE_ORDER_VIEW") :
                    (!grants.contains("ROLE_CUSTOMER_SESSION")
                     || customer.state() != com.venuenexus.session.api.SessionState.ACTIVE))
                throw Failure.forbidden();
            return customer(customer.tenantId(), customer.venueId(), customer.sessionId(), readOnly);
        }
        if (staff != null) {
            if (!staff.userId().toString().equals(auth.getName())
                    || (local != null && (!local.userId().equals(staff.userId())
                    || !Objects.equals(local.tenantId(), staff.tenantId())
                    || !staff.roles().contains(local.role().name())))) {
                throw Failure.forbidden();
            }
            return staff(staff, grants, true);
        }
        if (local != null) {
            if (!local.userId().equals(auth.getPrincipal()) || !grants.contains("ROLE_" + local.role().name()))
                throw Failure.forbidden();
            return staff(new ScopeContext.ScopePrincipal(local.userId(), local.tenantId(),
                    local.locationId() == null ? Set.of() : Set.of(local.locationId()),
                    Set.of(local.role().name())), grants, false);
        }
        // Legacy UUID-only customer credentials cannot authorize order operations.
        throw Failure.forbidden();
    }

    private Caller customer(UUID tenant, UUID venue, UUID session, boolean readOnly) {
        if (tenant == null || venue == null) throw Failure.forbidden();
        return new Caller(new Scope(tenant, venue), Actor.CUSTOMER, session, readOnly, Set.of(), false, Set.of());
    }

    private Caller staff(ScopeContext.ScopePrincipal principal, Set<String> grants, boolean keycloak) {
        if (principal.tenantId() == null || principal.isPlatformAdmin()) throw Failure.forbidden();
        String requested = selectedVenue.get();
        UUID venue;
        if (requested == null && principal.venueIds().size() == 1) {
            venue = principal.venueIds().iterator().next();
        } else {
            if (requested == null) throw Failure.invalid();
            try { venue = UUID.fromString(requested); }
            catch (IllegalArgumentException ex) { throw Failure.invalid(); }
        }
        if (!principal.canAccessVenue(venue)
                || locations.findByTenantIdAndId(principal.tenantId(), venue).isEmpty()) throw Failure.forbidden();
        var scope = new Scope(principal.tenantId(), venue);
        var allowed = RolePermissionMatrix.permissionsForRoleNames(principal.roles());
        var permissions = EnumSet.noneOf(Permission.class);
        for (var permission : allowed) {
            if (keycloak && !grants.contains(permission.name())) continue;
            switch (permission) {
                case ORDER_MANAGE, TICKET_WORK, OPS_RECOVER, STOCK_MANAGE ->
                        permissions.add(Permission.valueOf(permission.name()));
                default -> { /* Handled by the other modules. */ }
            }
        }
        boolean manager = principal.isTenantAdmin() || principal.hasRole(StaffRole.VENUE_MANAGER);
        if (manager) permissions.add(Permission.STAFF_USER_MANAGE);
        boolean all = manager || principal.hasRole(StaffRole.SUPERVISOR);
        Set<String> assigned = !all && permissions.contains(Permission.TICKET_WORK)
                ? store.departments(scope, principal.userId()) : Set.of();
        return new Caller(scope, Actor.STAFF, principal.userId(), false, permissions, all, assigned);
    }
}
