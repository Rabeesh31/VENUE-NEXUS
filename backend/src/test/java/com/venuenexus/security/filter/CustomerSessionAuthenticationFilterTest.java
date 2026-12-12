package com.venuenexus.security.filter;

import com.venuenexus.common.context.CustomerContextVerifier;
import com.venuenexus.common.context.VerifiedRequestContext;
import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.security.handler.JsonAuthenticationEntryPoint;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CustomerSessionAuthenticationFilterTest {

    private final CustomerContextVerifier verifier = mock(CustomerContextVerifier.class);
    private final JsonAuthenticationEntryPoint entryPoint = mock(JsonAuthenticationEntryPoint.class);
    private final CustomerSessionAuthenticationFilter filter =
            new CustomerSessionAuthenticationFilter(verifier, entryPoint);

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void setsOnlyCustomerAuthorityFromVerifiedSessionAndClearsContextAfterRequest() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/customer/menu");
        request.setServletPath("/api/v1/customer/menu");
        request.addHeader("X-Session-Id", sessionId.toString());
        request.addHeader("X-Tenant-Id", UUID.randomUUID().toString());
        request.addHeader("X-Actor-Role", "TENANT_ADMIN");
        when(verifier.resolveActiveSession(request)).thenReturn(VerifiedRequestContext.customer(tenantId, sessionId));
        AtomicBoolean chainReached = new AtomicBoolean();
        FilterChain chain = (req, res) -> {
            chainReached.set(true);
            var authentication = SecurityContextHolder.getContext().getAuthentication();
            assertThat(authentication.getPrincipal()).isEqualTo(sessionId);
            assertThat(authentication.getAuthorities()).extracting("authority").containsExactly("ROLE_CUSTOMER");
        };

        filter.doFilter(request, new MockHttpServletResponse(), chain);

        assertThat(chainReached).isTrue();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void rejectsInvalidSessionBeforeCallingProtectedController() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/customer/cart");
        request.setServletPath("/api/v1/customer/cart");
        when(verifier.resolveActiveSession(request)).thenThrow(
                new ApiException(ErrorCode.ACCESS_DENIED, "Verified customer credential is invalid or inactive"));
        AtomicBoolean chainReached = new AtomicBoolean();

        filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> chainReached.set(true));

        assertThat(chainReached).isFalse();
        verify(entryPoint).commence(any(), any(), any());
    }

    @Test
    void leavesNonCustomerRequestsForTheStaffJwtFilter() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/staff/menu");
        request.setServletPath("/api/v1/staff/menu");
        AtomicBoolean chainReached = new AtomicBoolean();

        filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> chainReached.set(true));

        assertThat(chainReached).isTrue();
        verify(verifier, never()).resolveActiveSession(any());
        verify(entryPoint, never()).commence(any(), any(), any());
    }
}
