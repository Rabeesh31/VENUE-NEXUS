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
    private final OrderViewVerifier orderView;
    @org.springframework.beans.factory.annotation.Autowired(required=false)
    private StayTokenVerifier hotel;
    public interface StayTokenVerifier {
        org.springframework.security.core.Authentication authenticateHotel(String token, boolean allowView);
    }

    public interface OrderViewVerifier {
        java.util.UUID verifyAndBind(String token);
        java.util.UUID verifyActive(String token);
        void clear();
    }

    public CustomerSessionAuthenticationFilter(CustomerContextVerifier customerContexts,
                                               JsonAuthenticationEntryPoint authenticationEntryPoint) {
        this(customerContexts, authenticationEntryPoint, null);
    }

    public CustomerSessionAuthenticationFilter(CustomerContextVerifier customerContexts,
                                               JsonAuthenticationEntryPoint authenticationEntryPoint,
                                               OrderViewVerifier orderView) {
        this.orderView = orderView;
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
            String authorization = request.getHeader("Authorization");
            String path = request.getRequestURI().substring(request.getContextPath().length());
            if (hotel!=null && path.matches("/api/v1/customer/(?:requests|service-catalog)(?:/.*)?")) {
                if (authorization==null || !authorization.startsWith("Bearer ") || request.getHeader("X-Session-Id")!=null)
                    throw new ApiException(com.venuenexus.common.error.ErrorCode.AUTH_TOKEN_INVALID);
                var token=authorization.substring(7);
                boolean allowView="GET".equals(request.getMethod()) && path.matches("/api/v1/customer/requests(/[a-fA-F0-9-]{36})?");
                SecurityContextHolder.getContext().setAuthentication(hotel.authenticateHotel(token,allowView));
                filterChain.doFilter(request,response);
                return;
            }
            if (orderView != null && path.matches("/api/v1/customer/(?:orders|requests|service-catalog)(?:/.*)?")) {
                if (authorization == null || !authorization.startsWith("Bearer ") || request.getHeader("X-Session-Id") != null)
                    throw new ApiException(com.venuenexus.common.error.ErrorCode.AUTH_TOKEN_INVALID);
                String token = authorization.substring(7);
                java.util.UUID session;
                String role;
                try {
                    session = orderView.verifyActive(token);
                    role = "ROLE_CUSTOMER_SESSION";
                } catch (ApiException invalidActive) {
                    if (!"GET".equals(request.getMethod()) || !path.matches("/api/v1/customer/(?:orders|requests)(/[a-fA-F0-9-]{36})?"))
                        throw invalidActive;
                    session = orderView.verifyAndBind(token);
                    role = "ROLE_ORDER_VIEW";
                }
                SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                        session.toString(), null, List.of(new SimpleGrantedAuthority(role))));
                filterChain.doFilter(request, response);
                return;
            }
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
            if (orderView != null) orderView.clear();
        }
    }
}
