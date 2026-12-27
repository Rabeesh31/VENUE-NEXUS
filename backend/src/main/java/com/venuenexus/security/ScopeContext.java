package com.venuenexus.security;

import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Request-scoped holder for the authenticated staff user's identity, tenant, venue scope, and roles.
 * Always cleared by {@link StaffContextFilter} in a {@code finally} block.
 */
public final class ScopeContext {

    private static final ThreadLocal<ScopePrincipal> CURRENT_SCOPE = new ThreadLocal<>();

    private ScopeContext() {
    }

    public static void set(ScopePrincipal principal) {
        CURRENT_SCOPE.set(Objects.requireNonNull(principal, "principal must not be null"));
    }

    public static Optional<ScopePrincipal> get() {
        return Optional.ofNullable(CURRENT_SCOPE.get());
    }

    public static ScopePrincipal require() {
        ScopePrincipal principal = CURRENT_SCOPE.get();
        if (principal == null) {
            throw new ApiException(ErrorCode.UNAUTHORIZED, "Staff scope context is required");
        }
        return principal;
    }

    public static void clear() {
        CURRENT_SCOPE.remove();
    }

    public record ScopePrincipal(
            UUID userId,
            UUID tenantId,
            Set<UUID> venueIds,
            Set<String> roles
    ) {
        public ScopePrincipal {
            Objects.requireNonNull(userId, "userId must not be null");
            venueIds = venueIds == null ? Set.of() : Set.copyOf(venueIds);
            roles = roles == null ? Set.of() : Set.copyOf(roles);
        }

        public boolean hasRole(StaffRole role) {
            return roles.contains(role.name());
        }

        public boolean isPlatformAdmin() {
            return hasRole(StaffRole.PLATFORM_ADMIN);
        }

        public boolean isTenantAdmin() {
            return hasRole(StaffRole.TENANT_ADMIN);
        }

        public boolean canAccessVenue(UUID venueId) {
            if (isPlatformAdmin()) {
                return false;
            }
            if (isTenantAdmin()) {
                return true;
            }
            return venueId != null && venueIds.contains(venueId);
        }

        public boolean canManageQrForVenue(UUID venueId) {
            if (isPlatformAdmin()) {
                return false;
            }
            if (isTenantAdmin()) {
                return true;
            }
            return hasRole(StaffRole.VENUE_MANAGER) && venueId != null && venueIds.contains(venueId);
        }
    }
}
