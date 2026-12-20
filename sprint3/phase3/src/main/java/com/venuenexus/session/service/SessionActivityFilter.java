package com.venuenexus.session.service;

import com.venuenexus.common.ApiException;
import com.venuenexus.common.ErrorCode;
import com.venuenexus.security.ApiSecurityErrorWriter;
import com.venuenexus.session.api.EndReason;
import com.venuenexus.session.api.SessionState;
import com.venuenexus.session.api.SessionView;
import com.venuenexus.session.config.SessionProperties;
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
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Authenticates {@code /api/v1/customer/**} requests, dispatching between customer session
 * credentials ({@code typ=session}) and read-only order-view credentials ({@code typ=order_view}).
 *
 * <p>Enforces the Sprint 3 10-minute PAID handoff window on {@code GET /api/v1/customer/session}
 * and {@code GET /api/v1/customer/payments/{id}} (with database fallback when Redis marker is missing),
 * and skips idle/absolute expiry while a payment is {@code PROCESSING}.
 */
public class SessionActivityFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";
    private static final String CUSTOMER_SESSION_PATH = "/api/v1/customer/session";
    private static final String CUSTOMER_SESSION_END_PATH = "/api/v1/customer/session/end";
    private static final Pattern CUSTOMER_PAYMENT_GET_PATH = Pattern.compile("^/api/v1/customer/payments/[^/]+$");

    private final SessionCredentialService credentialService;
    private final RedisSessionRevocationService revocationService;
    private final SessionServiceImpl sessionService;
    private final SessionProperties properties;
    private final ApiSecurityErrorWriter errorWriter;
    private final Clock clock;
    private final OrderViewFilter orderViewFilter;
    private final PaymentInFlightGuard paymentInFlightGuard;

    public SessionActivityFilter(
            SessionCredentialService credentialService,
            RedisSessionRevocationService revocationService,
            SessionServiceImpl sessionService,
            SessionProperties properties,
            ApiSecurityErrorWriter errorWriter,
            Clock clock
    ) {
        this(credentialService, revocationService, sessionService, properties, errorWriter, clock, null, null);
    }

    public SessionActivityFilter(
            SessionCredentialService credentialService,
            RedisSessionRevocationService revocationService,
            SessionServiceImpl sessionService,
            SessionProperties properties,
            ApiSecurityErrorWriter errorWriter,
            Clock clock,
            OrderViewFilter orderViewFilter,
            PaymentInFlightGuard paymentInFlightGuard
    ) {
        this.credentialService = credentialService;
        this.revocationService = revocationService;
        this.sessionService = sessionService;
        this.properties = properties;
        this.errorWriter = errorWriter;
        this.clock = clock;
        this.orderViewFilter = orderViewFilter;
        this.paymentInFlightGuard = paymentInFlightGuard;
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

            if (orderViewFilter != null
                    && OrderViewTokenService.EXPECTED_TYP.equals(OrderViewTokenService.peekTokenType(token))) {
                orderViewFilter.authenticateAndProceed(request, response, filterChain, token);
                return;
            }

            SessionCredentialService.CredentialClaims claims;
            try {
                claims = credentialService.verify(token);
                if (claims == null) {
                    SecurityContextHolder.clearContext();
                    errorWriter.writeError(request, response, ErrorCode.SESSION_EXPIRED, "Invalid session credential");
                    return;
                }
            } catch (ApiException ex) {
                SecurityContextHolder.clearContext();
                errorWriter.writeError(request, response, ex.getErrorCode(), ex.getMessage());
                return;
            }

            RedisSessionRevocationService.RevocationState revState = safeGetRevocationState(claims.sessionId());
            boolean allowPendingOrClosed = isAllowedForPendingOrClosed(request);

            // Fast-reject non-handoff hard revocations outside Sprint 2 status/end routes
            if (revState == RedisSessionRevocationService.RevocationState.REVOKED && !allowPendingOrClosed) {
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
                if (session.endReason() == EndReason.PAID) {
                    if (revState == RedisSessionRevocationService.RevocationState.REVOKED
                            || !isWithinPaidHandoffGrace(session, now)) {
                        SecurityContextHolder.clearContext();
                        errorWriter.writeError(
                                request,
                                response,
                                HttpStatus.UNAUTHORIZED,
                                ErrorCode.SESSION_NOT_ACTIVE,
                                "Paid session handoff period has expired"
                        );
                        return;
                    }
                    if (!isAllowedForPaidHandoff(request)) {
                        SecurityContextHolder.clearContext();
                        errorWriter.writeError(
                                request,
                                response,
                                HttpStatus.UNAUTHORIZED,
                                ErrorCode.SESSION_NOT_ACTIVE,
                                "Session closed after payment; only session status and payment poll are permitted"
                        );
                        return;
                    }
                } else if (!allowPendingOrClosed) {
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
                    boolean inFlight = paymentInFlightGuard != null
                            && paymentInFlightGuard.isPaymentInFlight(claims.sessionId());
                    if (!inFlight) {
                        sessionService.expireIdle(claims.tenantId(), claims.sessionId());
                        SecurityContextHolder.clearContext();
                        errorWriter.writeError(request, response, ErrorCode.SESSION_EXPIRED, "Session expired due to inactivity");
                        return;
                    }
                }
                if (safeTryAcquireActivityTouch(claims.sessionId())) {
                    sessionService.touchActivity(claims.tenantId(), claims.sessionId(), now);
                    effectiveLastActivity = now;
                }
            }

            boolean readOnly = session.state() == SessionState.CLOSED;
            CustomerSessionContext.CustomerSessionPrincipal principal = new CustomerSessionContext.CustomerSessionPrincipal(
                    session.sessionId(),
                    session.tenantId(),
                    session.venueId(),
                    session.resourceId(),
                    session.state(),
                    effectiveLastActivity,
                    session.expiresAt(),
                    session.endReason(),
                    session.endedAt(),
                    readOnly
            );
            CustomerSessionContext.set(principal);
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

    private boolean isWithinPaidHandoffGrace(SessionView session, Instant now) {
        if (session.endedAt() == null) {
            return false;
        }
        Instant graceDeadline = session.endedAt()
                .plus(properties.getHandoffGraceMinutes(), ChronoUnit.MINUTES);
        return !now.isAfter(graceDeadline);
    }

    private RedisSessionRevocationService.RevocationState safeGetRevocationState(java.util.UUID sessionId) {
        try {
            RedisSessionRevocationService.RevocationState state = revocationService.getRevocationState(sessionId);
            if (state != null && state != RedisSessionRevocationService.RevocationState.NONE) {
                return state;
            }
            // Fallback for mocks overriding only isRevoked(...)
            return revocationService.isRevoked(sessionId)
                    ? RedisSessionRevocationService.RevocationState.REVOKED
                    : RedisSessionRevocationService.RevocationState.NONE;
        } catch (RuntimeException ex) {
            // If Redis fails for a session credential check, decide from DB (Step 3.3).
            return RedisSessionRevocationService.RevocationState.NONE;
        }
    }

    private boolean safeTryAcquireActivityTouch(java.util.UUID sessionId) {
        try {
            return revocationService.tryAcquireActivityTouch(sessionId);
        } catch (RuntimeException ex) {
            return false;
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

    private static boolean isAllowedForPaidHandoff(HttpServletRequest request) {
        String path = request.getRequestURI();
        return HttpMethod.GET.matches(request.getMethod())
                && (CUSTOMER_SESSION_PATH.equals(path) || CUSTOMER_PAYMENT_GET_PATH.matcher(path).matches());
    }
}
