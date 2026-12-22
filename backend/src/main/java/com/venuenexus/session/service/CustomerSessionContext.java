package com.venuenexus.session.service;

import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.session.entity.SessionEndReason;
import com.venuenexus.session.entity.SessionState;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Request-scoped holder for the verified customer session principal.
 */
public final class CustomerSessionContext {

    private static final ThreadLocal<CustomerSessionPrincipal> CURRENT_SESSION = new ThreadLocal<>();

    private CustomerSessionContext() {
    }

    public static void set(CustomerSessionPrincipal principal) {
        CURRENT_SESSION.set(Objects.requireNonNull(principal, "principal must not be null"));
    }

    public static Optional<CustomerSessionPrincipal> get() {
        return Optional.ofNullable(CURRENT_SESSION.get());
    }

    public static CustomerSessionPrincipal require() {
        CustomerSessionPrincipal principal = CURRENT_SESSION.get();
        if (principal == null) {
            throw new ApiException(ErrorCode.SESSION_EXPIRED, "Customer session context is required");
        }
        return principal;
    }

    public static void clear() {
        CURRENT_SESSION.remove();
    }

    public record CustomerSessionPrincipal(
            UUID sessionId,
            UUID tenantId,
            UUID venueId,
            UUID resourceId,
            SessionState state,
            Instant lastActivityAt,
            Instant expiresAt,
            SessionEndReason endReason
    ) {
    }
}
