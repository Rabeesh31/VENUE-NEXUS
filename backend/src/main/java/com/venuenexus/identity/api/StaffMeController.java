package com.venuenexus.identity.api;

import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.security.ScopeContext;
import com.venuenexus.security.StaffPermission;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Staff identity contract consumed by Flutter Staff Operations (Luckshana) and React (Yuvan).
 */
@RestController
@RequestMapping("/api/v1/staff")
public class StaffMeController {

    private static final Set<String> KNOWN_PERMISSIONS = StaffPermission.ALL.stream()
            .map(Enum::name)
            .collect(java.util.stream.Collectors.toUnmodifiableSet());

    @GetMapping("/me")
    public StaffMeResponse me(Authentication authentication) {
        ScopeContext.ScopePrincipal principal = ScopeContext.get();
        if (principal == null || authentication == null || !authentication.isAuthenticated()) {
            throw new ApiException(ErrorCode.UNAUTHORIZED);
        }

        List<String> roles = principal.roles().stream().sorted().toList();
        List<String> permissions = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(KNOWN_PERMISSIONS::contains)
                .distinct()
                .sorted()
                .toList();
        List<UUID> venueIds = principal.venueIds().stream().sorted().toList();

        return new StaffMeResponse(principal.userId(), principal.tenantId(), venueIds, roles, permissions);
    }

    public record StaffMeResponse(
            UUID userId,
            UUID tenantId,
            List<UUID> venueIds,
            List<String> roles,
            List<String> permissions
    ) {}
}
