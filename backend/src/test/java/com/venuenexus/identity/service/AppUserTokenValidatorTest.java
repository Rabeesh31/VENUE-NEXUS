package com.venuenexus.identity.service;

import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.identity.entity.AppUser;
import com.venuenexus.identity.repository.AppUserRepository;
import com.venuenexus.security.StaffRole;
import com.venuenexus.security.jwt.StaffTokenClaims;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AppUserTokenValidatorTest {

    @Mock
    private AppUserRepository appUserRepository;

    @Test
    void rejectsDeactivatedUser() {
        UUID userId = UUID.randomUUID();
        AppUser user = activeUser(userId);
        user.setStatus("DEACTIVATED");
        when(appUserRepository.findById(userId)).thenReturn(java.util.Optional.of(user));

        assertRejects(userId);
    }

    @Test
    void rejectsRoleDrift() {
        UUID userId = UUID.randomUUID();
        AppUser user = activeUser(userId);
        user.setRole(StaffRole.STAFF.name());
        when(appUserRepository.findById(userId)).thenReturn(java.util.Optional.of(user));

        assertRejects(userId, StaffRole.TENANT_ADMIN);
    }

    @Test
    void rejectsTenantScopeDrift() {
        UUID userId = UUID.randomUUID();
        AppUser user = activeUser(userId);
        user.setTenantId(UUID.randomUUID());
        when(appUserRepository.findById(userId)).thenReturn(java.util.Optional.of(user));

        StaffTokenClaims claims = claims(userId, StaffRole.TENANT_ADMIN, UUID.randomUUID());
        assertThatThrownBy(() -> new AppUserTokenValidator(appUserRepository).validate(claims))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.AUTH_INVALID_CREDENTIALS);
    }

    @Test
    void acceptsMatchingActiveUser() {
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        AppUser user = activeUser(userId);
        user.setTenantId(tenantId);
        user.setRole(StaffRole.TENANT_ADMIN.name());
        when(appUserRepository.findById(userId)).thenReturn(java.util.Optional.of(user));

        new AppUserTokenValidator(appUserRepository).validate(claims(userId, StaffRole.TENANT_ADMIN, tenantId));
    }

    private void assertRejects(UUID userId) {
        assertRejects(userId, StaffRole.TENANT_ADMIN);
    }

    private void assertRejects(UUID userId, StaffRole role) {
        assertThatThrownBy(() -> new AppUserTokenValidator(appUserRepository)
                .validate(claims(userId, role, null)))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.AUTH_INVALID_CREDENTIALS);
    }

    private AppUser activeUser(UUID userId) {
        AppUser user = AppUser.builder()
                .status("ACTIVE")
                .available(true)
                .role(StaffRole.TENANT_ADMIN.name())
                .build();
        user.setId(userId);
        return user;
    }

    private StaffTokenClaims claims(UUID userId, StaffRole role, UUID tenantId) {
        return new StaffTokenClaims(
                userId, "STAFF", role, tenantId, null, null, null,
                "jti-" + userId, "venue-nexus-staff", "venue-nexus",
                Instant.now(), Instant.now().plusSeconds(900));
    }
}
