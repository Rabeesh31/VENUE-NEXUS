package com.venuenexus.session.service;

import com.venuenexus.common.ApiException;
import com.venuenexus.common.ErrorCode;
import com.venuenexus.session.api.EndReason;
import com.venuenexus.session.api.SessionState;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Request-scoped context holding the validated customer session for {@code /api/v1/customer/**} requests.
 * Always cleared by {@code SessionActivityFilter} in {@code finally}.
 */
public final class CustomerSessionContext {

    private static final ThreadLocal<CustomerSessionPrincipal> CURRENT = new ThreadLocal<>();

    private CustomerSessionContext() {
    }

    public static void set(CustomerSessionPrincipal principal) {
        CURRENT.set(Objects.requireNonNull(principal, "principal must not be null"));
    }

    public static Optional<CustomerSessionPrincipal> get() {
        return Optional.ofNullable(CURRENT.get());
    }

    public static CustomerSessionPrincipal require() {
        CustomerSessionPrincipal principal = CURRENT.get();
        if (principal == null) {
            throw new ApiException(ErrorCode.SESSION_EXPIRED, "Customer session context is required");
        }
        return principal;
    }

    public static void clear() {
        CURRENT.remove();
    }

    public record CustomerSessionPrincipal(
            UUID sessionId,
            UUID tenantId,
            UUID venueId,
            UUID resourceId,
            SessionState state,
            Instant lastActivityAt,
            Instant expiresAt,
            EndReason endReason
    ) {
    }
}
