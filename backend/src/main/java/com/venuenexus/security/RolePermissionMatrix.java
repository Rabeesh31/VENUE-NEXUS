package com.venuenexus.security;

import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Authoritative role-to-permission matrix.
 * TENANT_ADMIN is built explicitly without {@code EnumSet.allOf} so it never receives AUDIT_VERIFY_PLATFORM.
 */
public final class RolePermissionMatrix {

    private static final Map<StaffRole, Set<StaffPermission>> MATRIX;

    static {
        EnumMap<StaffRole, Set<StaffPermission>> map = new EnumMap<>(StaffRole.class);
        map.put(StaffRole.STAFF, Collections.unmodifiableSet(EnumSet.of(
                StaffPermission.ORDER_MANAGE,
                StaffPermission.TICKET_WORK,
                StaffPermission.REFUND_REQUEST
        )));
        map.put(StaffRole.SUPERVISOR, Collections.unmodifiableSet(EnumSet.of(
                StaffPermission.ORDER_MANAGE,
                StaffPermission.TICKET_WORK,
                StaffPermission.PAYMENT_VIEW,
                StaffPermission.PAYMENT_SETTLE_OFFLINE,
                StaffPermission.REFUND_REQUEST,
                StaffPermission.OPS_RECOVER,
                StaffPermission.OPS_VIEW
        )));
        map.put(StaffRole.VENUE_MANAGER, Collections.unmodifiableSet(EnumSet.of(
                StaffPermission.ORDER_MANAGE,
                StaffPermission.TICKET_WORK,
                StaffPermission.PAYMENT_VIEW,
                StaffPermission.PAYMENT_SETTLE_OFFLINE,
                StaffPermission.REFUND_REQUEST,
                StaffPermission.REFUND_APPROVE,
                StaffPermission.OPS_RECOVER,
                StaffPermission.OPS_VIEW,
                StaffPermission.SETTINGS_MANAGE,
                StaffPermission.STOCK_MANAGE
        )));
        map.put(StaffRole.TENANT_ADMIN, Collections.unmodifiableSet(EnumSet.of(
                StaffPermission.ORDER_MANAGE,
                StaffPermission.TICKET_WORK,
                StaffPermission.PAYMENT_VIEW,
                StaffPermission.PAYMENT_SETTLE_OFFLINE,
                StaffPermission.REFUND_REQUEST,
                StaffPermission.REFUND_APPROVE,
                StaffPermission.OPS_RECOVER,
                StaffPermission.OPS_VIEW,
                StaffPermission.SETTINGS_MANAGE,
                StaffPermission.AI_ADMIN,
                StaffPermission.STOCK_MANAGE,
                StaffPermission.AUDIT_VERIFY_TENANT
        )));
        map.put(StaffRole.PLATFORM_ADMIN, Collections.unmodifiableSet(EnumSet.of(
                StaffPermission.AI_ADMIN,
                StaffPermission.AUDIT_VERIFY_PLATFORM
        )));
        MATRIX = Collections.unmodifiableMap(map);
    }

    private RolePermissionMatrix() {
    }

    public static boolean hasPermission(StaffRole role, StaffPermission permission) {
        if (role == null || permission == null) {
            return false;
        }
        return MATRIX.getOrDefault(role, Set.of()).contains(permission);
    }

    public static Set<StaffPermission> permissionsForRole(StaffRole role) {
        if (role == null) {
            return Set.of();
        }
        return MATRIX.getOrDefault(role, Set.of());
    }

    public static Set<StaffPermission> permissionsForRoles(Collection<StaffRole> roles) {
        if (roles == null || roles.isEmpty()) {
            return Set.of();
        }
        EnumSet<StaffPermission> resolved = EnumSet.noneOf(StaffPermission.class);
        for (StaffRole role : roles) {
            resolved.addAll(permissionsForRole(role));
        }
        return Collections.unmodifiableSet(resolved);
    }

    public static Set<StaffPermission> permissionsForRoleNames(Collection<String> roleNames) {
        if (roleNames == null || roleNames.isEmpty()) {
            return Set.of();
        }
        return roleNames.stream()
                .map(StaffRole::fromClaim)
                .flatMap(Optional::stream)
                .collect(Collectors.collectingAndThen(Collectors.toList(), RolePermissionMatrix::permissionsForRoles));
    }
}
