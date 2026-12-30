package com.venuenexus.security;

import java.util.EnumSet;
import java.util.Set;

/**
 * Staff permissions aligned with Sprint 3 Phase 3 plus Sprint 4 Phase 3 audit verification permissions.
 *
 * <p>{@link #AUDIT_VERIFY_TENANT} is granted only to {@link StaffRole#TENANT_ADMIN}.
 * {@link #AUDIT_VERIFY_PLATFORM} is granted only to {@link StaffRole#PLATFORM_ADMIN}.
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
    STOCK_MANAGE,
    AUDIT_VERIFY_TENANT,
    AUDIT_VERIFY_PLATFORM;

    public static final Set<StaffPermission> ALL = EnumSet.allOf(StaffPermission.class);
}
