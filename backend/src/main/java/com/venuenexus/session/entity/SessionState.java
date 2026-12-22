package com.venuenexus.session.entity;

/**
 * Customer session lifecycle states per Sprint 2 PRD FR-2-3.
 */
public enum SessionState {
    PENDING_OTP,
    PENDING_STAFF_CONFIRMATION,
    ACTIVE,
    ENDED_MANUAL,
    ENDED_PAID,
    EXPIRED,
    REVOKED;

    public boolean isActiveOrPendingConfirmation() {
        return this == PENDING_STAFF_CONFIRMATION || this == ACTIVE;
    }

    public boolean isTerminal() {
        return this == ENDED_MANUAL || this == ENDED_PAID || this == EXPIRED || this == REVOKED;
    }
}
