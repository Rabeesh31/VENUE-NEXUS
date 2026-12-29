package com.venuenexus.session.api;

/**
 * Frozen end reasons recorded when a session enters CLOSED.
 */
public enum EndReason {
    MANUAL,
    PAID,
    IDLE,
    REJECTED,
    REVOKED
}
