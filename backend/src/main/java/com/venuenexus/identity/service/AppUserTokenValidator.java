package com.venuenexus.identity.service;

import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.identity.entity.AppUser;
import com.venuenexus.identity.model.UserStatus;
import com.venuenexus.identity.repository.AppUserRepository;
import com.venuenexus.security.jwt.CurrentStaffTokenValidator;
import com.venuenexus.security.jwt.StaffTokenClaims;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import java.util.Objects;

@Component
@ConditionalOnProperty(name = "security.jwt.validate-current-user", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
public class AppUserTokenValidator implements CurrentStaffTokenValidator {

    private final AppUserRepository appUserRepository;

    @Override
    public void validate(StaffTokenClaims claims) {
        AppUser user = appUserRepository.findById(claims.uid())
                .orElseThrow(() -> new ApiException(ErrorCode.AUTH_INVALID_CREDENTIALS));
        if (UserStatus.fromString(user.getStatus()) != UserStatus.ACTIVE
                || !user.isAvailable()
                || !claims.rol().name().equals(user.getRole())
                || !Objects.equals(claims.tid(), user.getTenantId())
                || !Objects.equals(claims.oid(), user.getOrganisationId())
                || !Objects.equals(claims.lid(), user.getLocationId())
                || !Objects.equals(claims.did(), user.getDepartmentId())) {
            throw new ApiException(ErrorCode.AUTH_INVALID_CREDENTIALS);
        }
    }
}
