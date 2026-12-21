package com.venuenexus.session.domain;

import com.venuenexus.session.api.EndReason;
import com.venuenexus.session.api.SessionState;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Table-driven state machine for {@link SessionState} transitions.
 */
public final class SessionTransitions {

    private static final Map<SessionState, Set<EndReason>> ALLOWED_CLOSURES = new EnumMap<>(SessionState.class);

    static {
        ALLOWED_CLOSURES.put(
                SessionState.PENDING_STAFF_CONFIRMATION,
                EnumSet.of(EndReason.REJECTED, EndReason.REVOKED, EndReason.MANUAL)
        );
        ALLOWED_CLOSURES.put(
                SessionState.ACTIVE,
                EnumSet.of(EndReason.MANUAL, EndReason.IDLE, EndReason.PAID, EndReason.REVOKED)
        );
        ALLOWED_CLOSURES.put(
                SessionState.CLOSED,
                EnumSet.noneOf(EndReason.class)
        );
    }

    private SessionTransitions() {
    }

    /**
     * Checks whether transitioning from {@code from} (may be {@code null} on creation)
     * to {@code to} with optional {@code endReason} is permitted.
     */
    public static boolean isAllowed(SessionState from, SessionState to, EndReason endReason) {
        if (to == null) {
            return false;
        }
        if (from == null) {
            return to == SessionState.PENDING_STAFF_CONFIRMATION && endReason == null;
        }
        if (from == SessionState.CLOSED) {
            return false;
        }
        if (from == SessionState.PENDING_STAFF_CONFIRMATION && to == SessionState.ACTIVE) {
            return endReason == null;
        }
        if (to == SessionState.CLOSED) {
            if (endReason == null) {
                return false;
            }
            Set<EndReason> allowedReasons = ALLOWED_CLOSURES.getOrDefault(from, Set.of());
            return allowedReasons.contains(endReason);
        }
        return false;
    }

    /**
     * Validates a state transition or throws {@link InvalidSessionTransitionException}.
     */
    public static void assertAllowed(SessionState from, SessionState to, EndReason endReason) {
        if (!isAllowed(from, to, endReason)) {
            throw new InvalidSessionTransitionException(
                    "Invalid session state transition from " + Objects.toString(from, "NONE")
                            + " to " + to + (endReason != null ? " (" + endReason + ")" : "")
            );
        }
    }
}
