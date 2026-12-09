package com.venuenexus.session.controller;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.venuenexus.session.api.EndReason;
import com.venuenexus.session.api.SessionState;

/**
 * Response payload for {@code GET /api/v1/customer/session}.
 *
 * <p>When {@code state == CLOSED}, only {@code state} and {@code endReason} are populated (Assumption A5).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record CustomerSessionStatusResponse(
        SessionState state,
        String resource,
        Long idleExpiresInSeconds,
        EndReason endReason
) {
    public static CustomerSessionStatusResponse closed(EndReason endReason) {
        return new CustomerSessionStatusResponse(SessionState.CLOSED, null, null, endReason);
    }

    public static CustomerSessionStatusResponse pending(String resourceName) {
        return new CustomerSessionStatusResponse(SessionState.PENDING_STAFF_CONFIRMATION, resourceName, null, null);
    }

    public static CustomerSessionStatusResponse active(String resourceName, long idleExpiresInSeconds) {
        return new CustomerSessionStatusResponse(SessionState.ACTIVE, resourceName, idleExpiresInSeconds, null);
    }
}
