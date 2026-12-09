package com.venuenexus.session.api;

/**
 * Frozen customer session states (Sprint 2 Phase 3).
 * No PENDING_OTP, ENDED_MANUAL, ENDED_PAID, or EXPIRED states exist.
 */
public enum SessionState {
    PENDING_STAFF_CONFIRMATION,
    ACTIVE,
    CLOSED
}
