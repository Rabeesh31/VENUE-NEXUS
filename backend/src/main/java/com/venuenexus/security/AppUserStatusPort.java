package com.venuenexus.security;

import java.util.UUID;

/**
 * Port for checking whether a staff user is enabled in {@code app_user}.
 * Stubbed in standalone phase3; wire to {@code AppUserRepository} during integration.
 */
public interface AppUserStatusPort {
    boolean isUserEnabled(UUID userId);
}
