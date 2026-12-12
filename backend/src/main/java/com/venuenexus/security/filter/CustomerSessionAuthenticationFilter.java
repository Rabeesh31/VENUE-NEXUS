package com.venuenexus.security.filter;

import com.venuenexus.common.context.CustomerContextVerifier;
import com.venuenexus.common.context.VerifiedRequestContext;
import com.venuenexus.common.error.ApiException;
import com.venuenexus.security.handler.JsonAuthenticationEntryPoint;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/** Authenticates customer routes only after a persisted active session credential is verified. */
public class CustomerSessionAuthenticationFilter extends OncePerRequestFilter {

    private static final String CUSTOMER_PATH_PREFIX = "/api/v1/customer/";

    private final CustomerContextVerifier customerContexts;
    private final JsonAuthenticationEntryPoint authenticationEntryPoint;

    public CustomerSessionAuthenticationFilter(CustomerContextVerifier customerContexts,
                                               JsonAuthenticationEntryPoint authenticationEntryPoint) {
        this.customerContexts = customerContexts;
        this.authenticationEntryPoint = authenticationEntryPoint;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        String contextPath = request.getContextPath();
        if (path != null && contextPath != null && !contextPath.isEmpty() && path.startsWith(contextPath)) {
            path = path.substring(contextPath.length());
        }
        return path == null || !path.startsWith(CUSTOMER_PATH_PREFIX);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        try {
            VerifiedRequestContext context = customerContexts.resolveActiveSession(request);
            var authentication = new UsernamePasswordAuthenticationToken(
                    context.sessionId(), null, List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER")));
            SecurityContextHolder.getContext().setAuthentication(authentication);
            filterChain.doFilter(request, response);
        } catch (ApiException exception) {
            request.setAttribute(JsonAuthenticationEntryPoint.AUTH_EXCEPTION_ATTR, exception);
            authenticationEntryPoint.commence(request, response,
                    new InsufficientAuthenticationException("Active customer session required", exception));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
