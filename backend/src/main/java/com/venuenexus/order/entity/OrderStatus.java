package com.venuenexus.order.entity;

/**
 * Order lifecycle states (Sprint 2 creates {@code PLACED}; Sprint 3 adds {@code PREPARING},
 * {@code REJECTED}, and workflow transitions.
 */
public enum OrderStatus {
    PLACED,
    ACCEPTED,
    PREPARING,
    READY,
    SERVED,
    COMPLETED,
    REJECTED,
    CANCELLED
}
