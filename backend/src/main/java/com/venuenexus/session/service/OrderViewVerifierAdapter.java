package com.venuenexus.session.service;

import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.security.filter.CustomerSessionAuthenticationFilter.OrderViewVerifier;
import com.venuenexus.session.api.SessionState;
import com.venuenexus.session.repository.CustomerSessionRepository;
import io.jsonwebtoken.Jwts;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

/** Reads Phase 3 order_view credentials using this backend's existing JJWT dependency. */
@Component
@ConditionalOnProperty(name = "venue.orders.enabled", havingValue = "true")
public class OrderViewVerifierAdapter implements OrderViewVerifier {
    private final CustomerSessionRepository sessions;
    private final StringRedisTemplate redis;
    private final SecretKeySpec key;
    private final SecretKeySpec activeKey;

    public OrderViewVerifierAdapter(CustomerSessionRepository sessions, StringRedisTemplate redis,
            @Value("${nexus.session.order-view-signing-key:${ORDER_VIEW_SIGNING_KEY:}}") String secret,
            @Value("${SESSION_CREDENTIAL_SIGNING_KEY:}") String activeSecret) {
        byte[] active = activeSecret.getBytes(StandardCharsets.UTF_8);
        if (activeSecret.isBlank() || active.length < 32 || activeSecret.equals(secret))
            throw new IllegalStateException("Configure a distinct session signing key of at least 32 bytes");
        activeKey = new SecretKeySpec(active,"HmacSHA256");
        this.sessions = sessions;
        this.redis = redis;
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (secret.isBlank() || bytes.length < 32) throw new IllegalStateException("Missing or short order-view key");
        key = new SecretKeySpec(bytes, "HmacSHA256");
    }

    @Override
    public UUID verifyAndBind(String token) {
        clear();
        try {
            var jwt = Jwts.parser().verifyWith(key).require("typ", "order_view").build().parseSignedClaims(token);
            var claims = jwt.getPayload();
            UUID session = UUID.fromString(claims.get("sid", String.class));
            UUID tenant = UUID.fromString(claims.get("tid", String.class));
            Instant expires = claims.getExpiration().toInstant();
            String jti = session + ":ov";
            if (!"HS256".equals(jwt.getHeader().getAlgorithm()) || !jti.equals(claims.getId())
                    || !expires.isAfter(Instant.now())
                    || !Boolean.FALSE.equals(redis.hasKey("nexus:s2:session:order-view:revoked:" + jti))) {
                throw new ApiException(ErrorCode.ORDER_VIEW_EXPIRED);
            }
            var row = sessions.findByTenantIdAndId(tenant, session).orElseThrow();
            if (row.getEndedAt() == null || !tenant.equals(row.getTenantId()) || !session.equals(row.getId()))
                throw new ApiException(ErrorCode.ORDER_VIEW_EXPIRED);
            CustomerSessionContext.set(new CustomerSessionContext.CustomerSessionPrincipal(session, tenant,
                    row.getVenueId(), row.getResourceId(), SessionState.CLOSED,
                    row.getLastActivityAt() == null ? null : row.getLastActivityAt().toInstant(),
                    expires, null, row.getEndedAt().toInstant(), true));
            return session;
        } catch (RuntimeException ex) {
            // Never expose token contents, parser diagnostics or Redis details to clients.
            throw new ApiException(ErrorCode.ORDER_VIEW_EXPIRED);
        }
    }

    @Override
    public UUID verifyActive(String token) {
        clear();
        try {
            var jwt = Jwts.parser().verifyWith(activeKey).require("typ","session").build().parseSignedClaims(token);
            var claims = jwt.getPayload();
            UUID session = UUID.fromString(claims.get("sid",String.class));
            UUID tenant = UUID.fromString(claims.get("tid",String.class));
            UUID resource = UUID.fromString(claims.get("rid",String.class));
            Instant expires = claims.getExpiration().toInstant();
            if (!"HS256".equals(jwt.getHeader().getAlgorithm()) || !expires.isAfter(Instant.now())
                    || !Boolean.FALSE.equals(redis.hasKey("nexus:s2:session:revoked:" + session)))
                throw new IllegalArgumentException();
            var row = sessions.findByTenantIdAndId(tenant,session).orElseThrow();
            if (!session.equals(row.getId()) || !tenant.equals(row.getTenantId()) || !resource.equals(row.getResourceId())
                    || row.getState()!=com.venuenexus.session.entity.SessionState.ACTIVE || row.getEndedAt()!=null
                    || !row.getExpiresAt().toInstant().isAfter(Instant.now())) throw new IllegalArgumentException();
            CustomerSessionContext.set(new CustomerSessionContext.CustomerSessionPrincipal(session,tenant,
                    row.getVenueId(),resource,SessionState.ACTIVE,
                    row.getLastActivityAt()==null?null:row.getLastActivityAt().toInstant(),expires,null,null,false));
            return session;
        } catch (RuntimeException invalid) {
            throw new ApiException(ErrorCode.AUTH_TOKEN_INVALID);
        }
    }

    @Override public void clear() { CustomerSessionContext.clear(); }
}
