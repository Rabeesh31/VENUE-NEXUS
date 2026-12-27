package com.venuenexus.session.entity;

/**
 * Reason a {@link CustomerSession} entered a terminal state.
 */
public enum SessionEndReason {
    MANUAL,
    PAID,
    IDLE,
    REJECTED,
    REVOKED
}
