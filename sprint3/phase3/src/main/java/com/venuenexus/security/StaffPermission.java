package com.venuenexus.security;

import java.util.EnumSet;
import java.util.Set;

/**
 * Frozen Sprint 3 permission names per TRD §4 TR-3-14 and Task 01.
 *
 * <p>Tenant and venue scope are still enforced explicitly in services; these permissions authorize
 * the functional capability before/alongside scope checks.
 */
public enum StaffPermission {
    ORDER_MANAGE,
    TICKET_WORK,
    PAYMENT_VIEW,
    PAYMENT_SETTLE_OFFLINE,
    REFUND_REQUEST,
    REFUND_APPROVE,
    OPS_RECOVER,
    OPS_VIEW,
    SETTINGS_MANAGE,
    AI_ADMIN,
    STOCK_MANAGE;

    public static final Set<StaffPermission> ALL = EnumSet.allOf(StaffPermission.class);
}
