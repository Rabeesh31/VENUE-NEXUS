package com.venuenexus.security;

import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.security.context.CurrentStaff;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Populates BOTH context sets on {@code main} from a validated Keycloak JWT:
 * <ul>
 *   <li>{@link TenantContext} and {@link ScopeContext}</li>
 *   <li>{@link com.venuenexus.security.context.TenantContext}, {@link com.venuenexus.security.context.ScopeContext}, and {@link CurrentStaff}</li>
 * </ul>
 * Rejects unknown roles, missing/invalid {@code tenant_id} for non-platform roles,
 * {@code PLATFORM_ADMIN} tokens carrying {@code tenant_id}, and disabled {@code app_user} accounts.
 * Guarantees cleanup of all ThreadLocals in {@code finally}.
 */
public class StaffContextFilter extends OncePerRequestFilter {

    private final ApiSecurityErrorWriter errorWriter;
    private final AppUserStatusPort appUserStatusPort;

    public StaffContextFilter(ApiSecurityErrorWriter errorWriter) {
        this(errorWriter, userId -> true);
    }

    public StaffContextFilter(ApiSecurityErrorWriter errorWriter, AppUserStatusPort appUserStatusPort) {
        this.errorWriter = errorWriter;
        this.appUserStatusPort = appUserStatusPort == null ? (userId -> true) : appUserStatusPort;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        try {
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            if (authentication instanceof JwtAuthenticationToken jwtAuth && jwtAuth.isAuthenticated()) {
                ScopeContext.ScopePrincipal principal;
                try {
                    principal = buildPrincipal(jwtAuth.getToken());
                } catch (IllegalArgumentException ex) {
                    SecurityContextHolder.clearContext();
                    errorWriter.writeError(request, response, ErrorCode.UNAUTHORIZED, ex.getMessage());
                    return;
                }

                if (!appUserStatusPort.isUserEnabled(principal.userId())) {
                    SecurityContextHolder.clearContext();
                    errorWriter.writeError(request, response, ErrorCode.UNAUTHORIZED, "Staff account is disabled");
                    return;
                }

                StaffRole primaryRole = StaffRole.valueOf(principal.roles().iterator().next());
                UUID firstVenue = principal.venueIds().stream().findFirst().orElse(null);

                // Set package com.venuenexus.security contexts
                if (principal.tenantId() != null) {
                    TenantContext.set(principal.tenantId());
                    request.setAttribute("X-Tenant-Id", principal.tenantId().toString());
                }
                ScopeContext.set(principal);

                // Set package com.venuenexus.security.context contexts (matches main's StaffJwtFilter)
                com.venuenexus.security.context.TenantContext.setTenantId(principal.tenantId());
                com.venuenexus.security.context.ScopeContext.set(
                        new com.venuenexus.security.context.ScopeContext(primaryRole, principal.tenantId(), null, firstVenue, null)
                );
                CurrentStaff.set(
                        new CurrentStaff(principal.userId(), primaryRole, principal.tenantId(), null, firstVenue, null, jwtAuth.getToken().getId())
                );

                request.setAttribute("X-Actor-Id", principal.userId().toString());
                request.setAttribute("X-Actor-Role", primaryRole.name());
                if (!principal.venueIds().isEmpty()) {
                    request.setAttribute("X-Venue-Ids", principal.venueIds().stream()
                            .map(UUID::toString)
                            .collect(Collectors.joining(",")));
                }
            }

            filterChain.doFilter(request, response);
        } finally {
            clearAllContexts();
        }
    }

    private void clearAllContexts() {
        TenantContext.clear();
        ScopeContext.clear();
        com.venuenexus.security.context.TenantContext.clear();
        com.venuenexus.security.context.ScopeContext.clear();
        CurrentStaff.clear();
    }

    private ScopeContext.ScopePrincipal buildPrincipal(Jwt jwt) {
        UUID userId = parseRequiredUuid(jwt.getSubject(), "Invalid or missing subject claim");
        if (KeycloakJwtAuthenticationConverter.hasUnknownRole(jwt)) {
            throw new IllegalArgumentException("Token contains unknown staff role");
        }
        List<StaffRole> roles = KeycloakJwtAuthenticationConverter.extractRoles(jwt);
        if (roles.isEmpty()) {
            throw new IllegalArgumentException("Missing recognized staff role claim");
        }

        UUID tenantId = parseOptionalUuid(jwt.getClaimAsString("tenant_id"), "Invalid tenant_id claim");
        boolean hasPlatformRole = roles.contains(StaffRole.PLATFORM_ADMIN);
        boolean hasNonPlatformRole = roles.stream().anyMatch(r -> r != StaffRole.PLATFORM_ADMIN);

        if (hasNonPlatformRole && tenantId == null) {
            throw new IllegalArgumentException("Non-platform staff token must include tenant_id");
        }
        if (hasPlatformRole && tenantId != null) {
            throw new IllegalArgumentException("PLATFORM_ADMIN token must not include tenant_id");
        }

        Set<UUID> venueIds = parseVenueIds(jwt.getClaim("venue_ids"));
        Set<String> roleNames = roles.stream().map(StaffRole::name).collect(Collectors.toUnmodifiableSet());

        return new ScopeContext.ScopePrincipal(userId, tenantId, venueIds, roleNames);
    }

    private static UUID parseRequiredUuid(String raw, String errorMessage) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException(errorMessage);
        }
        try {
            return UUID.fromString(raw.trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException(errorMessage, ex);
        }
    }

    private static UUID parseOptionalUuid(String raw, String errorMessage) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(raw.trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException(errorMessage, ex);
        }
    }

    private static Set<UUID> parseVenueIds(Object rawClaim) {
        if (rawClaim == null) {
            return Set.of();
        }
        if (!(rawClaim instanceof Collection<?> items)) {
            throw new IllegalArgumentException("Invalid venue_ids claim");
        }
        Set<UUID> result = new LinkedHashSet<>();
        for (Object item : items) {
            if (item == null || item.toString().isBlank()) {
                continue;
            }
            try {
                result.add(UUID.fromString(item.toString().trim()));
            } catch (IllegalArgumentException ex) {
                throw new IllegalArgumentException("Invalid UUID in venue_ids claim", ex);
            }
        }
        return Set.copyOf(result);
    }
}
