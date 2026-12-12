package com.venuenexus.session.entity;

public enum SessionState {
    PENDING_OTP,
    PENDING_STAFF_CONFIRMATION,
    ACTIVE,
    ENDED_MANUAL,
    ENDED_PAID,
    EXPIRED,
    REVOKED
}
