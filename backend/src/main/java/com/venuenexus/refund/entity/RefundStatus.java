package com.venuenexus.refund.entity;

/**
 * Refund lifecycle states.
 */
public enum RefundStatus {
    REQUESTED,
    APPROVED,
    REJECTED,
    PROCESSING,
    COMPLETED,
    FAILED
}
