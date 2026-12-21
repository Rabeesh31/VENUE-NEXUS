package com.venuenexus.security;

import java.util.Arrays;
import java.util.Optional;

/**
 * Frozen staff role names for VENUE NEXUS Phase 3.
 */
public enum StaffRole {
    PLATFORM_ADMIN(true, false),
    TENANT_ADMIN(true, true),
    VENUE_MANAGER(true, true),
    SUPERVISOR(false, true),
    STAFF(false, true);

    private final boolean mfaRequired;
    private final boolean venueScopedSessionActor;

    StaffRole(boolean mfaRequired, boolean venueScopedSessionActor) {
        this.mfaRequired = mfaRequired;
        this.venueScopedSessionActor = venueScopedSessionActor;
    }

    public boolean isMfaRequired() {
        return mfaRequired;
    }

    public boolean canActOnSessions() {
        return venueScopedSessionActor;
    }

    public static Optional<StaffRole> fromClaim(String value) {
        if (value == null || value.isBlank()) {
            return Optional.empty();
        }
        return Arrays.stream(values())
                .filter(role -> role.name().equals(value))
                .findFirst();
    }
}
