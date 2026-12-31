package com.venuenexus.session.service;

import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.security.filter.CustomerSessionAuthenticationFilter.OrderViewVerifier;
import com.venuenexus.session.api.EndReason;
import com.venuenexus.session.api.SessionState;
import com.venuenexus.session.config.SessionProperties;
import com.venuenexus.session.domain.SessionTransitions;
import com.venuenexus.session.entity.CustomerSession;
import com.venuenexus.session.entity.SessionEndReason;
import com.venuenexus.session.repository.CustomerSessionRepository;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Verifies {@code typ=session} and {@code typ=order_view} bearer tokens using JJWT,
 * binds {@link CustomerSessionContext}, enforces fail-closed Redis revocation checks,
 * restricts {@code order_view} to permitted GET routes, and enforces {@code PAID_HANDOFF} grace.
 */
@Service
public class OrderViewVerifierAdapter implements OrderViewVerifier {

    private static final String CUSTOMER_SESSION_PATH = "/api/v1/customer/session";
    private static final String CUSTOMER_SESSION_END_PATH = "/api/v1/customer/session/end";
    private static final Pattern CUSTOMER_PAYMENT_GET_PATH = Pattern.compile("^/api/v1/customer/payments/[^/]+$");
    private static final Pattern ALLOWED_ORDER_VIEW_PATH = Pattern.compile("^/api/v1/customer/(orders|receipts)(/[^/]+)?$");

    private final CustomerSessionRepository sessions;
    private final StringRedisTemplate redis;
    private final SecretKey orderViewKey;
    private final SecretKey activeKey;
    private final SessionProperties sessionProperties;
    private final PaymentInFlightGuard paymentInFlightGuard;
    private final SessionServiceImpl sessionService;
    private final Clock clock;

    /**
     * Preserved 4-argument constructor for direct unit tests (e.g. {@code Phase3BridgeTest}).
     */
    public OrderViewVerifierAdapter(
            CustomerSessionRepository sessions,
            StringRedisTemplate redis,
            @Value("${nexus.session.order-view-signing-key:${ORDER_VIEW_SIGNING_KEY:}}") String secret,
            @Value("${nexus.session.credential-signing-key:${SESSION_CREDENTIAL_SIGNING_KEY:}}") String activeSecret
    ) {
        this(sessions, redis, secret, activeSecret, new SessionProperties(), null, null, Clock.systemUTC());
    }

    @Autowired
    public OrderViewVerifierAdapter(
            CustomerSessionRepository sessions,
            StringRedisTemplate redis,
            @Value("${nexus.session.order-view-signing-key:${ORDER_VIEW_SIGNING_KEY:}}") String secret,
            @Value("${nexus.session.credential-signing-key:${SESSION_CREDENTIAL_SIGNING_KEY:}}") String activeSecret,
            ObjectProvider<SessionProperties> sessionPropertiesProvider,
            ObjectProvider<PaymentInFlightGuard> paymentInFlightGuardProvider,
            ObjectProvider<SessionServiceImpl> sessionServiceProvider,
            ObjectProvider<Clock> clockProvider
    ) {
        this(
                sessions,
                redis,
                secret,
                activeSecret,
                sessionPropertiesProvider != null ? sessionPropertiesProvider.getIfAvailable(SessionProperties::new) : new SessionProperties(),
                paymentInFlightGuardProvider != null ? paymentInFlightGuardProvider.getIfAvailable() : null,
                sessionServiceProvider != null ? sessionServiceProvider.getIfAvailable() : null,
                clockProvider != null ? clockProvider.getIfAvailable(Clock::systemUTC) : Clock.systemUTC()
        );
    }

    public OrderViewVerifierAdapter(
            CustomerSessionRepository sessions,
            StringRedisTemplate redis,
            String secret,
            String activeSecret,
            SessionProperties sessionProperties,
            PaymentInFlightGuard paymentInFlightGuard,
            SessionServiceImpl sessionService,
            Clock clock
    ) {
        this.sessions = Objects.requireNonNull(sessions, "sessions must not be null");
        this.redis = Objects.requireNonNull(redis, "redis must not be null");
        this.sessionProperties = sessionProperties != null ? sessionProperties : new SessionProperties();
        this.paymentInFlightGuard = paymentInFlightGuard;
        this.sessionService = sessionService;
        this.clock = clock != null ? clock : Clock.systemUTC();

        String resolvedSessionSecret = firstNonBlank(activeSecret, this.sessionProperties.getCredentialSigningKey());
        String resolvedOrderViewSecret = firstNonBlank(secret, this.sessionProperties.getOrderViewSigningKey());

        byte[] activeBytes = resolvedSessionSecret == null ? new byte[0] : resolvedSessionSecret.trim().getBytes(StandardCharsets.UTF_8);
        if (resolvedSessionSecret == null || resolvedSessionSecret.isBlank()
                || activeBytes.length < 32
                || resolvedSessionSecret.trim().equals(resolvedOrderViewSecret == null ? "" : resolvedOrderViewSecret.trim())) {
            throw new IllegalStateException("Configure a distinct session signing key of at least 32 bytes");
        }
        this.activeKey = Keys.hmacShaKeyFor(activeBytes);

        byte[] orderViewBytes = resolvedOrderViewSecret == null ? new byte[0] : resolvedOrderViewSecret.trim().getBytes(StandardCharsets.UTF_8);
        if (resolvedOrderViewSecret == null || resolvedOrderViewSecret.isBlank() || orderViewBytes.length < 32) {
            throw new IllegalStateException("Missing or short order-view key");
        }
        this.orderViewKey = Keys.hmacShaKeyFor(orderViewBytes);
    }

    @Override
    public VerifiedCustomerAuth authenticateBearer(String token, String method, String path) {
        clear();
        String hintedType = OrderViewTokenService.peekTokenType(token);
        if (OrderViewTokenService.EXPECTED_TYP.equals(hintedType)) {
            UUID sid = verifyOrderView(token, method, path);
            return new VerifiedCustomerAuth(sid, "ROLE_ORDER_VIEW");
        }
        UUID sid = verifySession(token, method, path);
        return new VerifiedCustomerAuth(sid, "ROLE_CUSTOMER_SESSION");
    }

    @Override
    public UUID verifyAndBind(String token) {
        return verifyOrderView(token, HttpMethod.GET.name(), "/api/v1/customer/orders");
    }

    @Override
    public UUID verifyActive(String token) {
        return verifySession(token, null, null);
    }

    private UUID verifyOrderView(String token, String method, String path) {
        clear();
        if (token == null || token.isBlank()) {
            throw new ApiException(ErrorCode.ORDER_VIEW_EXPIRED);
        }
        UUID sessionId;
        UUID tenantId;
        Instant expires;
        try {
            Jws<Claims> jwt = Jwts.parser()
                    .verifyWith(orderViewKey)
                    .require("typ", OrderViewTokenService.EXPECTED_TYP)
                    .clock(() -> Date.from(clock.instant()))
                    .build()
                    .parseSignedClaims(token);
            Claims claims = jwt.getPayload();
            sessionId = UUID.fromString(claims.get("sid", String.class));
            tenantId = UUID.fromString(claims.get("tid", String.class));
            Date exp = claims.getExpiration();
            if (exp == null) {
                throw new ApiException(ErrorCode.ORDER_VIEW_EXPIRED);
            }
            expires = exp.toInstant();
            String jti = OrderViewTokenService.jtiForSession(sessionId);
            if (!Jwts.SIG.HS256.getId().equals(jwt.getHeader().getAlgorithm())
                    || !jti.equals(claims.getId())
                    || !expires.isAfter(clock.instant())) {
                throw new ApiException(ErrorCode.ORDER_VIEW_EXPIRED);
            }
            if (method != null && path != null && !isAllowedOrderViewRoute(method, path)) {
                throw new ApiException(
                        ErrorCode.SESSION_NOT_ACTIVE, "Order-view credential cannot access this route");
            }
            if (!Boolean.FALSE.equals(redis.hasKey(RedisKeys.orderViewRevoked(jti)))) {
                throw new ApiException(ErrorCode.ORDER_VIEW_EXPIRED);
            }
        } catch (ApiException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw new ApiException(ErrorCode.ORDER_VIEW_EXPIRED);
        }

        CustomerSession row = sessions.findByTenantIdAndId(tenantId, sessionId)
                .orElseThrow(() -> new ApiException(ErrorCode.ORDER_VIEW_EXPIRED));
        if (row.getEndedAt() == null
                || !tenantId.equals(row.getTenantId())
                || !sessionId.equals(row.getId())
                || row.getState() != com.venuenexus.session.entity.SessionState.ENDED_PAID
                || row.getEndReason() != SessionEndReason.PAID) {
            throw new ApiException(ErrorCode.ORDER_VIEW_EXPIRED);
        }

        CustomerSessionContext.set(new CustomerSessionContext.CustomerSessionPrincipal(
                sessionId,
                tenantId,
                row.getVenueId(),
                row.getResourceId(),
                SessionState.CLOSED,
                row.getLastActivityAt() == null ? null : row.getLastActivityAt().toInstant(),
                expires,
                SessionTransitions.toApiEndReason(row.getEndReason()),
                row.getEndedAt().toInstant(),
                true
        ));
        return sessionId;
    }

    private UUID verifySession(String token, String method, String path) {
        clear();
        if (token == null || token.isBlank()) {
            throw new ApiException(ErrorCode.AUTH_TOKEN_INVALID);
        }

        UUID sessionId;
        UUID tenantId;
        UUID resourceId;
        Instant expires;
        try {
            Jws<Claims> jwt = Jwts.parser()
                    .verifyWith(activeKey)
                    .clock(() -> Date.from(clock.instant()))
                    .build()
                    .parseSignedClaims(token);
            if (!Jwts.SIG.HS256.getId().equals(jwt.getHeader().getAlgorithm())) {
                throw new ApiException(ErrorCode.AUTH_TOKEN_INVALID);
            }
            Claims claims = jwt.getPayload();
            String typ = claims.get("typ", String.class);
            if (typ == null || typ.isBlank()) {
                throw new ApiException(ErrorCode.AUTH_TOKEN_INVALID);
            }
            if (!SessionCredentialService.EXPECTED_TYP.equals(typ)) {
                throw new ApiException(ErrorCode.AUTH_TOKEN_WRONG_TYPE);
            }
            Date exp = claims.getExpiration();
            if (exp == null || !exp.toInstant().isAfter(clock.instant())) {
                throw new ApiException(ErrorCode.AUTH_TOKEN_EXPIRED);
            }
            expires = exp.toInstant();
            sessionId = UUID.fromString(claims.get("sid", String.class));
            tenantId = UUID.fromString(claims.get("tid", String.class));
            resourceId = UUID.fromString(claims.get("rid", String.class));
        } catch (ApiException ex) {
            throw ex;
        } catch (ExpiredJwtException ex) {
            throw new ApiException(ErrorCode.AUTH_TOKEN_EXPIRED);
        } catch (JwtException | IllegalArgumentException | NullPointerException ex) {
            throw new ApiException(ErrorCode.AUTH_TOKEN_INVALID);
        }

        RedisSessionRevocationService.RevocationState revState = readRevocationStateFailClosed(sessionId);
        boolean routeSpecified = method != null && path != null;
        boolean allowPendingOrClosed = routeSpecified && isAllowedForPendingOrClosed(method, path);

        if (revState == RedisSessionRevocationService.RevocationState.REVOKED && !allowPendingOrClosed) {
            throw new ApiException(ErrorCode.AUTH_TOKEN_REVOKED, "Session credential has been revoked");
        }

        CustomerSession row = sessions.findByTenantIdAndId(tenantId, sessionId)
                .orElseThrow(() -> new ApiException(ErrorCode.AUTH_TOKEN_INVALID));
        if (!sessionId.equals(row.getId())
                || !tenantId.equals(row.getTenantId())
                || !resourceId.equals(row.getResourceId())) {
            throw new ApiException(ErrorCode.AUTH_TOKEN_INVALID);
        }

        Instant now = clock.instant();
        Instant effectiveLastActivity = row.getLastActivityAt() == null ? null : row.getLastActivityAt().toInstant();
        Instant endedAt = row.getEndedAt() == null ? null : row.getEndedAt().toInstant();
        SessionState apiState = SessionTransitions.toApiState(row.getState());
        EndReason apiEndReason = SessionTransitions.toApiEndReason(row.getEndReason());

        if (apiState == SessionState.CLOSED) {
            if (row.getState() == com.venuenexus.session.entity.SessionState.ENDED_PAID
                    && row.getEndReason() == SessionEndReason.PAID) {
                if (revState == RedisSessionRevocationService.RevocationState.REVOKED
                        || !isWithinPaidHandoffGrace(endedAt, now)) {
                    throw new ApiException(
                            ErrorCode.SESSION_NOT_ACTIVE, "Paid session handoff period has expired");
                }
                if (!routeSpecified || !isAllowedForPaidHandoff(method, path)) {
                    throw new ApiException(
                            ErrorCode.SESSION_NOT_ACTIVE,
                            "Session closed after payment; only session status and payment poll are permitted");
                }
            } else {
                if (!allowPendingOrClosed) {
                    throw new ApiException(ErrorCode.SESSION_NOT_ACTIVE, "Customer session is closed");
                }
            }
        } else if (apiState == SessionState.PENDING_STAFF_CONFIRMATION) {
            if (revState == RedisSessionRevocationService.RevocationState.REVOKED) {
                throw new ApiException(ErrorCode.AUTH_TOKEN_REVOKED, "Session credential has been revoked");
            }
            if (!routeSpecified || !allowPendingOrClosed) {
                throw new ApiException(ErrorCode.SESSION_NOT_ACTIVE, "Session is awaiting staff confirmation");
            }
        } else {
            if (revState != RedisSessionRevocationService.RevocationState.NONE) {
                throw new ApiException(ErrorCode.AUTH_TOKEN_REVOKED, "Session credential has been revoked");
            }
            if (row.getEndedAt() != null || row.getExpiresAt() == null) {
                throw new ApiException(ErrorCode.AUTH_TOKEN_INVALID);
            }
            boolean absoluteExpired = !row.getExpiresAt().toInstant().isAfter(now);
            boolean idleExpired = effectiveLastActivity != null
                    && now.isAfter(effectiveLastActivity.plus(sessionProperties.getIdleTimeoutMinutes(), ChronoUnit.MINUTES));
            if (absoluteExpired || idleExpired) {
                boolean inFlight = paymentInFlightGuard != null && paymentInFlightGuard.isPaymentInFlight(sessionId);
                if (!inFlight) {
                    if (sessionService != null) {
                        sessionService.expireIdle(tenantId, sessionId);
                    }
                    throw new ApiException(ErrorCode.AUTH_TOKEN_EXPIRED, "Customer session has expired");
                }
            }
            if (tryAcquireActivityTouch(sessionId) && sessionService != null) {
                sessionService.touchActivity(tenantId, sessionId, now);
                effectiveLastActivity = now;
            }
        }

        boolean readOnly = apiState == SessionState.CLOSED;
        CustomerSessionContext.set(new CustomerSessionContext.CustomerSessionPrincipal(
                sessionId,
                tenantId,
                row.getVenueId(),
                resourceId,
                apiState,
                effectiveLastActivity,
                expires,
                apiEndReason,
                endedAt,
                readOnly
        ));
        return sessionId;
    }

    private RedisSessionRevocationService.RevocationState readRevocationStateFailClosed(UUID sessionId) {
        String key = RedisKeys.revokedSession(sessionId);
        try {
            Boolean hasKey = redis.hasKey(key);
            if (hasKey == null) {
                throw new ApiException(ErrorCode.AUTH_TOKEN_REVOKED, "Session revocation check unavailable");
            }
            if (!Boolean.TRUE.equals(hasKey)) {
                return RedisSessionRevocationService.RevocationState.NONE;
            }
            var ops = redis.opsForValue();
            if (ops == null) {
                return RedisSessionRevocationService.RevocationState.REVOKED;
            }
            String marker = ops.get(key);
            if (RedisSessionRevocationService.MARKER_PAID_HANDOFF.equals(marker)) {
                return RedisSessionRevocationService.RevocationState.PAID_HANDOFF;
            }
            return RedisSessionRevocationService.RevocationState.REVOKED;
        } catch (ApiException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw new ApiException(ErrorCode.AUTH_TOKEN_REVOKED, "Session revocation check failed");
        }
    }

    private boolean tryAcquireActivityTouch(UUID sessionId) {
        try {
            var ops = redis.opsForValue();
            if (ops == null) {
                return false;
            }
            Duration throttle = Duration.ofSeconds(sessionProperties.getActivityThrottleSeconds());
            return Boolean.TRUE.equals(ops.setIfAbsent(
                    RedisKeys.activityTouch(sessionId),
                    RedisSessionRevocationService.MARKER_REVOKED,
                    throttle));
        } catch (RuntimeException ex) {
            return false;
        }
    }

    private boolean isWithinPaidHandoffGrace(Instant endedAt, Instant now) {
        if (endedAt == null) {
            return false;
        }
        Instant graceDeadline = endedAt.plus(sessionProperties.getHandoffGraceMinutes(), ChronoUnit.MINUTES);
        return !now.isAfter(graceDeadline);
    }

    private static boolean isAllowedOrderViewRoute(String method, String path) {
        return HttpMethod.GET.matches(method) && ALLOWED_ORDER_VIEW_PATH.matcher(path).matches();
    }

    private static boolean isAllowedForPendingOrClosed(String method, String path) {
        return (HttpMethod.GET.matches(method) && CUSTOMER_SESSION_PATH.equals(path))
                || (HttpMethod.POST.matches(method) && CUSTOMER_SESSION_END_PATH.equals(path));
    }

    private static boolean isAllowedForPaidHandoff(String method, String path) {
        return HttpMethod.GET.matches(method)
                && (CUSTOMER_SESSION_PATH.equals(path) || CUSTOMER_PAYMENT_GET_PATH.matcher(path).matches());
    }

    private static String firstNonBlank(String primary, String secondary) {
        if (primary != null && !primary.isBlank()) {
            return primary;
        }
        return secondary;
    }

    @Override
    public void clear() {
        CustomerSessionContext.clear();
    }
}
