package com.venuenexus.security.context;

import com.venuenexus.common.context.CustomerContextVerifier;
import com.venuenexus.common.context.VerifiedRequestContext;
import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Objects;

/** Resolves request context exclusively from authenticated server-side state. */
@Component
public class VerifiedRequestContextResolver {

    private final ObjectProvider<CustomerContextVerifier> customerContextVerifiers;

    public VerifiedRequestContextResolver(ObjectProvider<CustomerContextVerifier> customerContextVerifiers) {
        this.customerContextVerifiers = customerContextVerifiers;
    }

    /** Request headers are deliberately ignored for staff identity and scope. */
    public VerifiedRequestContext resolveStaffContext(HttpServletRequest request) {
        Objects.requireNonNull(request, "request");
        CurrentStaff staff = CurrentStaff.require();
        ScopeContext scope = ScopeContext.require();

        if (staff.role() != scope.role()
                || !Objects.equals(staff.tenantId(), scope.tenantId())
                || !Objects.equals(staff.organisationId(), scope.organisationId())
                || !Objects.equals(staff.locationId(), scope.locationId())
                || !Objects.equals(staff.departmentId(), scope.departmentId())) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "Verified staff identity and scope do not match");
        }

        return VerifiedRequestContext.staff(scope.tenantId(), staff.userId(), scope.role().name(),
                scope.organisationId(), scope.locationId(), scope.departmentId());
    }

    /** The configured verifier must load and validate an active customer session. */
    public VerifiedRequestContext resolveCustomerContext(HttpServletRequest request) {
        VerifiedRequestContext context = customerVerifier()
                .resolveActiveSession(Objects.requireNonNull(request, "request"));
        if (context == null || !context.isCustomer() || context.tenantId() == null) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "Verified active customer session is required");
        }
        return context;
    }

    /** QR onboarding context must be derived from a verified QR credential, never tenant headers. */
    public VerifiedRequestContext resolveCustomerTenantOnlyContext(HttpServletRequest request) {
        VerifiedRequestContext context = customerVerifier()
                .resolveTenantFromVerifiedQr(Objects.requireNonNull(request, "request"));
        if (context == null || context.tenantId() == null || context.isCustomer()) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "Verified QR tenant context is required");
        }
        return context;
    }

    private CustomerContextVerifier customerVerifier() {
        CustomerContextVerifier verifier = customerContextVerifiers.getIfAvailable();
        if (verifier == null) {
            throw new ApiException(ErrorCode.ACCESS_DENIED,
                    "Verified customer session context is not configured");
        }
        return verifier;
    }
}
