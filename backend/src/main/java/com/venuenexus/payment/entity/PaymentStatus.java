package com.venuenexus.payment.entity;

/**
 * Payment lifecycle states (independent of order operational status).
 */
public enum PaymentStatus {
    CREATED,
    PROCESSING,
    PAID,
    FAILED,
    CANCELLED;

    public boolean isOpen() {
        return this == CREATED || this == PROCESSING;
    }
}
