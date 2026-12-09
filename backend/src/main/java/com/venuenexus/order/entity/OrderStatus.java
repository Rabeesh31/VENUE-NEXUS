package com.venuenexus.order.entity;

/**
 * Order lifecycle states (Sprint 2 creates {@code PLACED}; Sprint 3 drives kitchen/serving transitions).
 */
public enum OrderStatus {
    PLACED,
    ACCEPTED,
    IN_PREPARATION,
    READY,
    SERVED,
    COMPLETED,
    CANCELLED
}
