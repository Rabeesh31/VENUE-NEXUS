package com.venuenexus.session.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.session.config.SessionProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Date;
import java.util.Objects;
import java.util.UUID;

/**
 * Issues and verifies HS256 read-only order-view credentials after automatic PAID logout.
 *
 * <p>Tokens are deterministic from stored session fields ({@code sid}, {@code tid}, {@code closedAt})
 * so repeated handoff calls produce the identical JWT with {@code exp = closedAt + orderViewTtlMinutes}.
 */
@Service
public class OrderViewTokenService {

    public static final String CLAIM_SID = "sid";
    public static final String CLAIM_TID = "tid";
    public static final String CLAIM_TYP = "typ";
    public static final String EXPECTED_TYP = "order_view";
    public static final String JTI_SUFFIX = ":ov";
    private static final int MIN_KEY_BYTES = 32;
    private static final String DEV_ONLY_ORDER_VIEW_KEY = "local-test-only-order-view-signing-key-32b!";
    private static final ObjectMapper PEEK_MAPPER = new ObjectMapper();

    private final SessionProperties properties;
    private final Environment environment;
    private final Clock clock;
    private SecretKey secretKey;

    public OrderViewTokenService(
            SessionProperties properties,
            Environment environment,
            Clock clock
    ) {
        this.properties = Objects.requireNonNull(properties, "properties must not be null");
        this.environment = Objects.requireNonNull(environment, "environment must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    @PostConstruct
    void initKey() {
        String rawKey = properties.getOrderViewSigningKey();
        String rawSessionKey = properties.getCredentialSigningKey();
        if (rawKey != null && !rawKey.isBlank()
                && rawSessionKey != null && !rawSessionKey.isBlank()
                && rawKey.trim().equals(rawSessionKey.trim())) {
            throw new IllegalStateException(
                    "ORDER_VIEW_SIGNING_KEY must be distinct from SESSION_CREDENTIAL_SIGNING_KEY");
        }

        boolean devOrTest = environment.acceptsProfiles(Profiles.of("local", "test"));
        byte[] bytes = rawKey == null ? new byte[0] : rawKey.trim().getBytes(StandardCharsets.UTF_8);

        if (isPlaceholder(rawKey) || bytes.length < MIN_KEY_BYTES) {
            if (!devOrTest) {
                throw new IllegalStateException(
                        "ORDER_VIEW_SIGNING_KEY must be configured with at least 32 bytes outside local/test profiles");
            }
            bytes = DEV_ONLY_ORDER_VIEW_KEY.getBytes(StandardCharsets.UTF_8);
        }
        this.secretKey = Keys.hmacShaKeyFor(bytes);
    }

    /**
     * Deterministically issues an HS256 order-view token from stored session attributes.
     */
    public String issueForClosedSession(UUID sessionId, UUID tenantId, Instant closedAt) {
        Objects.requireNonNull(sessionId, "sessionId must not be null");
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(closedAt, "closedAt must not be null");

        if (secretKey == null) {
            initKey();
        }

        Instant iat = closedAt.truncatedTo(ChronoUnit.SECONDS);
        Instant exp = iat.plus(properties.getOrderViewTtlMinutes(), ChronoUnit.MINUTES);
        String jti = jtiForSession(sessionId);

        return Jwts.builder()
                .id(jti)
                .claim(CLAIM_SID, sessionId.toString())
                .claim(CLAIM_TID, tenantId.toString())
                .claim(CLAIM_TYP, EXPECTED_TYP)
                .issuedAt(Date.from(iat))
                .expiration(Date.from(exp))
                .signWith(secretKey, Jwts.SIG.HS256)
                .compact();
    }

    public static String jtiForSession(UUID sessionId) {
        Objects.requireNonNull(sessionId, "sessionId must not be null");
        return sessionId + JTI_SUFFIX;
    }

    /**
     * Verifies algorithm ({@code HS256} only), HMAC signature, {@code typ=order_view}, required claims,
     * deterministic {@code jti}, and expiration. Throws {@code 401 ORDER_VIEW_EXPIRED} on any failure.
     */
    public OrderViewClaims verify(String token) {
        if (token == null || token.isBlank()) {
            throw new ApiException(ErrorCode.ORDER_VIEW_EXPIRED, "Missing order-view token");
        }
        if (secretKey == null) {
            initKey();
        }

        try {
            Jws<Claims> parsed = Jwts.parser()
                    .verifyWith(secretKey)
                    .clock(() -> Date.from(clock.instant()))
                    .build()
                    .parseSignedClaims(token);

            if (!Jwts.SIG.HS256.getId().equals(parsed.getHeader().getAlgorithm())) {
                throw new ApiException(ErrorCode.ORDER_VIEW_EXPIRED, "Invalid order-view token algorithm");
            }

            Claims claims = parsed.getPayload();
            if (!EXPECTED_TYP.equals(claims.get(CLAIM_TYP, String.class))) {
                throw new ApiException(ErrorCode.ORDER_VIEW_EXPIRED, "Invalid order-view token type");
            }

            Date exp = claims.getExpiration();
            if (exp == null || !exp.toInstant().isAfter(clock.instant())) {
                throw new ApiException(ErrorCode.ORDER_VIEW_EXPIRED, "Order-view token has expired");
            }

            UUID sessionId = UUID.fromString(claims.get(CLAIM_SID, String.class));
            UUID tenantId = UUID.fromString(claims.get(CLAIM_TID, String.class));
            String jti = claims.getId();
            if (jti == null || !jti.equals(jtiForSession(sessionId))) {
                throw new ApiException(ErrorCode.ORDER_VIEW_EXPIRED, "Invalid order-view token identifier");
            }
            return new OrderViewClaims(sessionId, tenantId, jti, exp.toInstant());
        } catch (ApiException ex) {
            throw ex;
        } catch (JwtException | IllegalArgumentException | NullPointerException ex) {
            throw new ApiException(ErrorCode.ORDER_VIEW_EXPIRED, "Invalid or expired order-view token", ex);
        }
    }

    /**
     * Untrusted dispatch hint reading only the unverified {@code typ} field of a well-formed 3-part
     * JWT payload so filters can select the verifier to run. Never grants authorization on its own.
     */
    public static String peekTokenType(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        String[] parts = token.split("\\.");
        if (parts.length != 3 || parts[1].isBlank()) {
            return null;
        }
        try {
            byte[] decoded = Base64.getUrlDecoder().decode(parts[1]);
            JsonNode root = PEEK_MAPPER.readTree(decoded);
            JsonNode typNode = root.get(CLAIM_TYP);
            return typNode != null && typNode.isTextual() ? typNode.asText() : null;
        } catch (Exception ex) {
            return null;
        }
    }

    private static boolean isPlaceholder(String value) {
        if (value == null || value.isBlank()) {
            return true;
        }
        String normalized = value.trim().toLowerCase();
        return normalized.startsWith("replace_with_")
                || normalized.startsWith("replace-with-")
                || normalized.startsWith("placeholder_")
                || normalized.contains("changeme");
    }

    public record OrderViewClaims(
            UUID sessionId,
            UUID tenantId,
            String jti,
            Instant expiresAt
    ) {
    }
}
