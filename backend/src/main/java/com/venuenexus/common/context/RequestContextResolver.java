package com.venuenexus.common.context;

import jakarta.servlet.http.HttpServletRequest;

public interface RequestContextResolver {
    AuthContext resolveStaffContext(HttpServletRequest request);

    AuthContext resolveCustomerContext(HttpServletRequest request);

    AuthContext resolveCustomerTenantOnlyContext(HttpServletRequest request);
}
