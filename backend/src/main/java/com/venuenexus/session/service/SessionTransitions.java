package com.venuenexus.session.service;

import com.venuenexus.session.entity.SessionEndReason;
import com.venuenexus.session.entity.SessionState;
import java.util.Objects;

/**
 * Enforces valid transitions across Phase 2's seven-state {@link SessionState} lifecycle.
 */
public final class SessionTransitions {

    private SessionTransitions() {
    }

    public static void assertAllowed(SessionState currentState, SessionState targetState, SessionEndReason endReason) {
        Objects.requireNonNull(targetState, "targetState must not be null");

        if (currentState == null) {
            if (targetState != SessionState.PENDING_STAFF_CONFIRMATION || endReason != null) {
                throw new InvalidSessionTransitionException(
                        "New sessions must enter PENDING_STAFF_CONFIRMATION without an endReason");
            }
            return;
        }

        if (currentState.isTerminal()) {
            throw new InvalidSessionTransitionException(
                    "Cannot transition terminal session from " + currentState + " to " + targetState);
        }

        boolean allowed = switch (currentState) {
            case PENDING_OTP -> (targetState == SessionState.PENDING_STAFF_CONFIRMATION && endReason == null)
                    || (targetState == SessionState.EXPIRED && endReason == SessionEndReason.IDLE)
                    || (targetState == SessionState.REVOKED
                        && (endReason == SessionEndReason.REVOKED || endReason == SessionEndReason.REJECTED));
            case PENDING_STAFF_CONFIRMATION -> (targetState == SessionState.ACTIVE && endReason == null)
                    || (targetState == SessionState.ENDED_MANUAL && endReason == SessionEndReason.MANUAL)
                    || (targetState == SessionState.EXPIRED && endReason == SessionEndReason.IDLE)
                    || (targetState == SessionState.REVOKED
                        && (endReason == SessionEndReason.REJECTED || endReason == SessionEndReason.REVOKED));
            case ACTIVE -> (targetState == SessionState.ENDED_MANUAL && endReason == SessionEndReason.MANUAL)
                    || (targetState == SessionState.ENDED_PAID && endReason == SessionEndReason.PAID)
                    || (targetState == SessionState.EXPIRED && endReason == SessionEndReason.IDLE)
                    || (targetState == SessionState.REVOKED && endReason == SessionEndReason.REVOKED);
            case ENDED_MANUAL, ENDED_PAID, EXPIRED, REVOKED -> false;
        };

        if (!allowed) {
            throw new InvalidSessionTransitionException(
                    "Invalid session transition: " + currentState + " -> " + targetState
                            + " (endReason=" + endReason + ")");
        }
    }
}
