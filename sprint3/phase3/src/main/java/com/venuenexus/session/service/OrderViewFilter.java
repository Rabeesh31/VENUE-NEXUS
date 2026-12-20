package com.venuenexus.session.service;

import com.venuenexus.common.ApiException;
import com.venuenexus.common.ErrorCode;
import com.venuenexus.security.ApiSecurityErrorWriter;
import com.venuenexus.session.api.SessionView;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Authenticates read-only {@code typ=order_view} Bearer tokens on the four permitted routes only:
 * <ul>
 *     <li>{@code GET /api/v1/customer/orders}</li>
 *     <li>{@code GET /api/v1/customer/orders/{id}}</li>
 *     <li>{@code GET /api/v1/customer/receipts}</li>
 *     <li>{@code GET /api/v1/customer/receipts/{id}}</li>
 * </ul>
 * All other routes return {@code 401 SESSION_NOT_ACTIVE}. Expired, tampered, wrong-typ,
 * {@code alg=none}, or revoked tokens return {@code 401 ORDER_VIEW_EXPIRED}.
 * If Redis revocation state cannot be verified, tokens are refused fail-closed.
 * Never extends {@code last_activity_at}.
 */
public class OrderViewFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";
    private static final Pattern ALLOWED_GET_PATH = Pattern.compile(
            "^/api/v1/customer/(orders|receipts)(/[^/]+)?$"
    );

    private final OrderViewTokenService tokenService;
    private final RedisSessionRevocationService revocationService;
    private final SessionServiceImpl sessionService;
    private final ApiSecurityErrorWriter errorWriter;

    public OrderViewFilter(
            OrderViewTokenService tokenService,
            RedisSessionRevocationService revocationService,
            SessionServiceImpl sessionService,
            ApiSecurityErrorWriter errorWriter
    ) {
        this.tokenService = Objects.requireNonNull(tokenService);
        this.revocationService = Objects.requireNonNull(revocationService);
        this.sessionService = Objects.requireNonNull(sessionService);
        this.errorWriter = Objects.requireNonNull(errorWriter);
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String token = extractBearerToken(request);
        if (token == null) {
            errorWriter.writeError(request, response, ErrorCode.ORDER_VIEW_EXPIRED, "Missing order-view token");
            return;
        }
        authenticateAndProceed(request, response, filterChain, token);
    }

    public void authenticateAndProceed(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain,
            String token
    ) throws ServletException, IOException {
        try {
            OrderViewTokenService.OrderViewClaims claims;
            try {
                claims = tokenService.verify(token);
            } catch (ApiException ex) {
                SecurityContextHolder.clearContext();
                errorWriter.writeError(request, response, ErrorCode.ORDER_VIEW_EXPIRED, ex.getMessage());
                return;
            }

            // Fail-closed revocation check: refuse if revoked OR if Redis check throws.
            boolean revoked;
            try {
                revoked = revocationService.isOrderViewRevoked(claims.jti());
            } catch (RuntimeException ex) {
                SecurityContextHolder.clearContext();
                errorWriter.writeError(
                        request,
                        response,
                        HttpStatus.UNAUTHORIZED,
                        ErrorCode.ORDER_VIEW_EXPIRED,
                        "Order-view revocation check unavailable"
                );
                return;
            }
            if (revoked) {
                SecurityContextHolder.clearContext();
                errorWriter.writeError(request, response, ErrorCode.ORDER_VIEW_EXPIRED, "Order-view token has been revoked");
                return;
            }

            if (!isAllowedOrderViewRoute(request)) {
                SecurityContextHolder.clearContext();
                errorWriter.writeError(
                        request,
                        response,
                        HttpStatus.UNAUTHORIZED,
                        ErrorCode.SESSION_NOT_ACTIVE,
                        "Order-view credential cannot access this route"
                );
                return;
            }

            SessionView session = sessionService.findSession(claims.tenantId(), claims.sessionId()).orElse(null);
            if (session == null) {
                SecurityContextHolder.clearContext();
                errorWriter.writeError(request, response, ErrorCode.ORDER_VIEW_EXPIRED, "Session not found");
                return;
            }

            CustomerSessionContext.CustomerSessionPrincipal principal = new CustomerSessionContext.CustomerSessionPrincipal(
                    session.sessionId(),
                    session.tenantId(),
                    session.venueId(),
                    session.resourceId(),
                    session.state(),
                    session.lastActivityAt(),
                    claims.expiresAt(),
                    session.endReason(),
                    session.endedAt(),
                    true
            );
            CustomerSessionContext.set(principal);
            request.setAttribute("X-Tenant-Id", session.tenantId().toString());
            request.setAttribute("X-Session-Id", session.sessionId().toString());
            SecurityContextHolder.getContext().setAuthentication(
                    new UsernamePasswordAuthenticationToken(
                            session.sessionId().toString(),
                            null,
                            List.of(
                                    new SimpleGrantedAuthority("ROLE_ORDER_VIEW"),
                                    new SimpleGrantedAuthority("ROLE_CUSTOMER_SESSION")
                            )
                    )
            );

            // Note: never touches last_activity_at for order-view requests.
            filterChain.doFilter(request, response);
        } finally {
            CustomerSessionContext.clear();
        }
    }

    public static boolean isAllowedOrderViewRoute(HttpServletRequest request) {
        return HttpMethod.GET.matches(request.getMethod())
                && ALLOWED_GET_PATH.matcher(request.getRequestURI()).matches();
    }

    private static String extractBearerToken(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.startsWith(BEARER_PREFIX)) {
            return null;
        }
        String token = header.substring(BEARER_PREFIX.length()).trim();
        return token.isEmpty() ? null : token;
    }
}
