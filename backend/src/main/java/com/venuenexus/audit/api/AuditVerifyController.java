package com.venuenexus.audit.api;

import com.venuenexus.audit.service.AuditLogService;
import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.common.filter.TraceIdFilter;
import com.venuenexus.security.ScopeContext;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Audit chain verification endpoint per TRD 8:
 * <ul>
 *   <li>{@code AUDIT_VERIFY_PLATFORM}: may verify any tenant, or platform chain when {@code tenantId} is omitted.</li>
 *   <li>{@code AUDIT_VERIFY_TENANT}: may verify only own tenant; other tenant returns 403.</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/v1/platform/audit")
public class AuditVerifyController {

    private final AuditLogService auditLogService;

    public AuditVerifyController(AuditLogService auditLogService) {
        this.auditLogService = auditLogService;
    }

    @GetMapping("/verify")
    @PreAuthorize("hasAnyAuthority('AUDIT_VERIFY_PLATFORM', 'AUDIT_VERIFY_TENANT')")
    public AuditLogService.VerifyResult verify(
            @RequestParam(name = "tenantId", required = false) UUID tenantId,
            Authentication authentication
    ) {
        ScopeContext.ScopePrincipal principal = ScopeContext.get();
        if (principal == null || authentication == null) {
            throw new ApiException(ErrorCode.UNAUTHORIZED);
        }

        boolean isPlatformVerifier = hasAuthority(authentication, "AUDIT_VERIFY_PLATFORM");
        UUID targetTenantId;
        if (isPlatformVerifier) {
            targetTenantId = tenantId; // null => platform chain
        } else {
            UUID ownTenant = principal.tenantId();
            if (ownTenant == null) {
                throw new ApiException(ErrorCode.ACCESS_DENIED);
            }
            if (tenantId != null && !tenantId.equals(ownTenant)) {
                throw new ApiException(ErrorCode.ACCESS_DENIED, "Cannot verify another tenant's audit chain");
            }
            targetTenantId = ownTenant;
        }

        AuditLogService.VerifyResult result = auditLogService.verify(targetTenantId);
        auditLogService.recordVerification(targetTenantId, principal.userId(), TraceIdFilter.getCurrentTraceId(), result);
        return result;
    }

    private static boolean hasAuthority(Authentication authentication, String authority) {
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(authority::equals);
    }
}
