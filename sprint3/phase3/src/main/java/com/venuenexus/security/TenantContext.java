package com.venuenexus.security;

import com.venuenexus.common.ApiException;
import com.venuenexus.common.ErrorCode;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Request-scoped holder for the authenticated staff tenant identifier.
 *
 * <p>Always cleared by {@link StaffContextFilter} in a {@code finally} block.
 */
public final class TenantContext {

    private static final ThreadLocal<UUID> CURRENT_TENANT = new ThreadLocal<>();

    private TenantContext() {
    }

    public static void set(UUID tenantId) {
        CURRENT_TENANT.set(Objects.requireNonNull(tenantId, "tenantId must not be null"));
    }

    public static Optional<UUID> get() {
        return Optional.ofNullable(CURRENT_TENANT.get());
    }

    public static UUID requireTenantId() {
        UUID tenantId = CURRENT_TENANT.get();
        if (tenantId == null) {
            throw new ApiException(ErrorCode.FORBIDDEN, "Tenant context is required");
        }
        return tenantId;
    }

    public static void clear() {
        CURRENT_TENANT.remove();
    }
}
