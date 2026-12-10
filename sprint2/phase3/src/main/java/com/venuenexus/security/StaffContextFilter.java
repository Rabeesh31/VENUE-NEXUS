package com.venuenexus.security;

import com.venuenexus.common.ErrorCode;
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

/**
 * Populates {@link TenantContext} and {@link ScopeContext} from a validated Keycloak staff JWT
 * and guarantees both contexts are cleared in {@code finally}.
 *
 * <p>Rejects tokens that carry a non-platform role without {@code tenant_id}, or a
 * {@code PLATFORM_ADMIN} token that carries a {@code tenant_id}.
 */
public class StaffContextFilter extends OncePerRequestFilter {

    private final ApiSecurityErrorWriter errorWriter;

    public StaffContextFilter(ApiSecurityErrorWriter errorWriter) {
        this.errorWriter = errorWriter;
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

                if (principal.tenantId() != null) {
                    TenantContext.set(principal.tenantId());
                    request.setAttribute("X-Tenant-Id", principal.tenantId().toString());
                }
                ScopeContext.set(principal);
                // Populate server-verified request attributes for downstream Phase 4 RequestContextResolver
                request.setAttribute("X-Actor-Id", principal.userId().toString());
                principal.roles().stream().findFirst().ifPresent(r -> request.setAttribute("X-Actor-Role", r));
                if (!principal.venueIds().isEmpty()) {
                    String venues = principal.venueIds().stream()
                            .map(UUID::toString)
                            .collect(java.util.stream.Collectors.joining(","));
                    request.setAttribute("X-Venue-Ids", venues);
                }
            }

            filterChain.doFilter(request, response);
        } finally {
            TenantContext.clear();
            ScopeContext.clear();
        }
    }

    private ScopeContext.ScopePrincipal buildPrincipal(Jwt jwt) {
        UUID userId = parseRequiredUuid(jwt.getSubject(), "Invalid or missing subject claim");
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
        Set<String> roleNames = roles.stream().map(StaffRole::name).collect(java.util.stream.Collectors.toUnmodifiableSet());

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
