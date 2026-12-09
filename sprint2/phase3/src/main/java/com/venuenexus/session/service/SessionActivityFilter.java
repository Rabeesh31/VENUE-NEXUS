package com.venuenexus.session.service;

import com.venuenexus.common.ApiException;
import com.venuenexus.common.ErrorCode;
import com.venuenexus.security.ApiSecurityErrorWriter;
import com.venuenexus.session.api.SessionState;
import com.venuenexus.session.api.SessionView;
import com.venuenexus.session.config.SessionProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * Authenticates {@code /api/v1/customer/**} requests using the signed session credential,
 * enforces Redis revocation and idle/absolute expiry, and throttles {@code last_activity_at} updates.
 */
public class SessionActivityFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";
    private static final String CUSTOMER_SESSION_PATH = "/api/v1/customer/session";
    private static final String CUSTOMER_SESSION_END_PATH = "/api/v1/customer/session/end";

    private final SessionCredentialService credentialService;
    private final RedisSessionRevocationService revocationService;
    private final SessionServiceImpl sessionService;
    private final SessionProperties properties;
    private final ApiSecurityErrorWriter errorWriter;
    private final Clock clock;

    public SessionActivityFilter(
            SessionCredentialService credentialService,
            RedisSessionRevocationService revocationService,
            SessionServiceImpl sessionService,
            SessionProperties properties,
            ApiSecurityErrorWriter errorWriter,
            Clock clock
    ) {
        this.credentialService = credentialService;
        this.revocationService = revocationService;
        this.sessionService = sessionService;
        this.properties = properties;
        this.errorWriter = errorWriter;
        this.clock = clock;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        try {
            String token = extractBearerToken(request);
            if (token == null) {
                errorWriter.writeError(request, response, ErrorCode.SESSION_EXPIRED, "Missing session credential");
                return;
            }

            SessionCredentialService.CredentialClaims claims;
            try {
                claims = credentialService.verify(token);
            } catch (ApiException ex) {
                SecurityContextHolder.clearContext();
                errorWriter.writeError(request, response, ex.getErrorCode(), ex.getMessage());
                return;
            }

            boolean allowPendingOrClosed = isAllowedForPendingOrClosed(request);

            if (revocationService.isRevoked(claims.sessionId()) && !allowPendingOrClosed) {
                SecurityContextHolder.clearContext();
                errorWriter.writeError(request, response, ErrorCode.SESSION_EXPIRED, "Session has ended");
                return;
            }

            SessionView session = sessionService.findSession(claims.tenantId(), claims.sessionId()).orElse(null);
            if (session == null) {
                SecurityContextHolder.clearContext();
                errorWriter.writeError(request, response, ErrorCode.SESSION_EXPIRED, "Session not found");
                return;
            }

            Instant now = Instant.now(clock);
            Instant effectiveLastActivity = session.lastActivityAt();

            if (session.state() == SessionState.CLOSED) {
                if (!allowPendingOrClosed) {
                    SecurityContextHolder.clearContext();
                    errorWriter.writeError(request, response, ErrorCode.SESSION_NOT_ACTIVE, "Session is closed");
                    return;
                }
            } else if (session.state() == SessionState.PENDING_STAFF_CONFIRMATION) {
                if (!allowPendingOrClosed) {
                    SecurityContextHolder.clearContext();
                    errorWriter.writeError(request, response, ErrorCode.SESSION_NOT_ACTIVE, "Session is awaiting staff confirmation");
                    return;
                }
            } else if (session.state() == SessionState.ACTIVE) {
                Instant idleDeadline = session.lastActivityAt()
                        .plus(properties.getIdleTimeoutMinutes(), ChronoUnit.MINUTES);
                if (now.isAfter(idleDeadline) || now.isAfter(session.expiresAt())) {
                    sessionService.expireIdle(claims.tenantId(), claims.sessionId());
                    SecurityContextHolder.clearContext();
                    errorWriter.writeError(request, response, ErrorCode.SESSION_EXPIRED, "Session expired due to inactivity");
                    return;
                }
                if (revocationService.tryAcquireActivityTouch(claims.sessionId())) {
                    sessionService.touchActivity(claims.tenantId(), claims.sessionId(), now);
                    effectiveLastActivity = now;
                }
            }

            CustomerSessionContext.CustomerSessionPrincipal principal = new CustomerSessionContext.CustomerSessionPrincipal(
                    session.sessionId(),
                    session.tenantId(),
                    session.venueId(),
                    session.resourceId(),
                    session.state(),
                    effectiveLastActivity,
                    session.expiresAt(),
                    session.endReason()
            );
            CustomerSessionContext.set(principal);
            // Populate server-verified request attributes for downstream Phase 4 RequestContextResolver
            request.setAttribute("X-Tenant-Id", session.tenantId().toString());
            request.setAttribute("X-Session-Id", session.sessionId().toString());
            SecurityContextHolder.getContext().setAuthentication(
                    new UsernamePasswordAuthenticationToken(
                            session.sessionId().toString(),
                            null,
                            List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER_SESSION"))
                    )
            );

            filterChain.doFilter(request, response);
        } finally {
            CustomerSessionContext.clear();
        }
    }

    private static String extractBearerToken(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.startsWith(BEARER_PREFIX)) {
            return null;
        }
        String token = header.substring(BEARER_PREFIX.length()).trim();
        return token.isEmpty() ? null : token;
    }

    private static boolean isAllowedForPendingOrClosed(HttpServletRequest request) {
        String path = request.getRequestURI();
        String method = request.getMethod();
        return (HttpMethod.GET.matches(method) && CUSTOMER_SESSION_PATH.equals(path))
                || (HttpMethod.POST.matches(method) && CUSTOMER_SESSION_END_PATH.equals(path));
    }
}
