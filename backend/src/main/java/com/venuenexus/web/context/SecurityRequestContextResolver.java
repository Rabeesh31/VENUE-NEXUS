package com.venuenexus.web.context;

import com.venuenexus.common.context.AuthContext;
import com.venuenexus.common.context.RequestContextResolver;
import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.session.service.CustomerSessionContext;
import com.venuenexus.venue.repository.LocationRepository;
import org.springframework.stereotype.Component;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Set;

/**
 * Resolves API scope exclusively from contexts populated by validated JWT/session filters.
 */
@Component
public class SecurityRequestContextResolver implements RequestContextResolver {

    private final LocationRepository locations;

    public SecurityRequestContextResolver(LocationRepository locations) {
        this.locations = locations;
    }

    @Override
    public AuthContext resolveStaffContext(HttpServletRequest request) {
        com.venuenexus.security.ScopeContext.ScopePrincipal staff = com.venuenexus.security.ScopeContext.get()
                .orElseThrow(() -> new ApiException(ErrorCode.UNAUTHORIZED, "Staff authentication is required."));
        if (staff.tenantId() == null) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "A tenant-scoped staff identity is required.");
        }
        com.venuenexus.security.context.ScopeContext localScope =
                com.venuenexus.security.context.ScopeContext.require();
        Set<java.util.UUID> allowedVenueIds = Set.of();
        if (localScope.isLocationScoped()) {
            allowedVenueIds = Set.of(localScope.locationId());
        } else if (localScope.isOrganisationScoped()) {
            allowedVenueIds = Set.copyOf(locations.findIdsByTenantIdAndOrganisationId(
                    localScope.tenantId(), localScope.organisationId()));
        }
        return new AuthContext(
                staff.tenantId(),
                staff.userId(),
                staff.roles().stream().findFirst().orElse(null),
                allowedVenueIds,
                null);
    }

    @Override
    public AuthContext resolveCustomerContext(HttpServletRequest request) {
        CustomerSessionContext.CustomerSessionPrincipal customer = CustomerSessionContext.get()
                .orElseThrow(() -> new ApiException(ErrorCode.SESSION_EXPIRED, "Customer session is required."));
        return new AuthContext(
                customer.tenantId(),
                null,
                "CUSTOMER_SESSION",
                Set.of(customer.venueId()),
                customer.sessionId());
    }

    @Override
    public AuthContext resolveCustomerTenantOnlyContext(HttpServletRequest request) {
        CustomerSessionContext.CustomerSessionPrincipal customer = CustomerSessionContext.get()
                .orElseThrow(() -> new ApiException(ErrorCode.SESSION_EXPIRED, "Customer session is required."));
        return new AuthContext(customer.tenantId(), null, "CUSTOMER_SESSION", Set.of(customer.venueId()), customer.sessionId());
    }
}
