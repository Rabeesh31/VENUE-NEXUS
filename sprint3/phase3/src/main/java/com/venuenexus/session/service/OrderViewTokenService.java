package com.venuenexus.session.service;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.JWTParser;
import com.nimbusds.jwt.SignedJWT;
import com.venuenexus.common.ApiException;
import com.venuenexus.common.ErrorCode;
import com.venuenexus.session.config.SessionProperties;
import jakarta.annotation.PostConstruct;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.text.ParseException;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.Objects;
import java.util.UUID;

/**
 * Issues and verifies read-only order-view credentials after automatic PAID logout (FR-3-12, TR-3-6, Step 3.4).
 *
 * <p>Tokens are deterministic from stored session fields ({@code sid}, {@code tid}, {@code endedAt})
 * so repeated handoff calls produce the exact same JWT string with {@code exp = ended_at + 120 minutes}.
 */
@Service
public class OrderViewTokenService {

    public static final String CLAIM_SID = "sid";
    public static final String CLAIM_TID = "tid";
    public static final String CLAIM_TYP = "typ";
    public static final String EXPECTED_TYP = "order_view";
    public static final String JTI_SUFFIX = ":ov";
    private static final int MIN_KEY_BYTES = 32;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final SessionProperties properties;
    private final Environment environment;
    private final Clock clock;
    private byte[] secretBytes;

    public OrderViewTokenService(
            SessionProperties properties,
            Environment environment,
            Clock clock
    ) {
        this.properties = Objects.requireNonNull(properties);
        this.environment = Objects.requireNonNull(environment);
        this.clock = Objects.requireNonNull(clock);
    }

    @PostConstruct
    void initKey() {
        String rawKey = properties.getOrderViewSigningKey();
        byte[] bytes = rawKey == null ? new byte[0] : rawKey.getBytes(StandardCharsets.UTF_8);
        boolean devOrTest = environment.acceptsProfiles(Profiles.of("local", "test"));

        if (bytes.length < MIN_KEY_BYTES) {
            if (!devOrTest) {
                throw new IllegalStateException(
                        "ORDER_VIEW_SIGNING_KEY must be configured with at least 32 bytes outside local/test profiles"
                );
            }
            byte[] generated = new byte[MIN_KEY_BYTES];
            SECURE_RANDOM.nextBytes(generated);
            bytes = generated;
        }
        this.secretBytes = bytes;
    }

    /**
     * Deterministically issues an HS256 order-view token from stored session attributes.
     */
    public String issueForClosedSession(UUID sessionId, UUID tenantId, Instant closedAt) {
        Objects.requireNonNull(sessionId, "sessionId must not be null");
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(closedAt, "closedAt must not be null");

        Instant iat = closedAt.truncatedTo(ChronoUnit.SECONDS);
        Instant exp = iat.plus(properties.getOrderViewTtlMinutes(), ChronoUnit.MINUTES);
        String jti = jtiForSession(sessionId);

        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .jwtID(jti)
                .claim(CLAIM_SID, sessionId.toString())
                .claim(CLAIM_TID, tenantId.toString())
                .claim(CLAIM_TYP, EXPECTED_TYP)
                .issueTime(Date.from(iat))
                .expirationTime(Date.from(exp))
                .build();

        try {
            SignedJWT signedJwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
            signedJwt.sign(new MACSigner(secretBytes));
            return signedJwt.serialize();
        } catch (JOSEException ex) {
            throw new IllegalStateException("Failed to sign order-view token", ex);
        }
    }

    public static String jtiForSession(UUID sessionId) {
        return sessionId.toString() + JTI_SUFFIX;
    }

    /**
     * Verifies algorithm ({@code HS256} only; rejects {@code none}), HMAC signature, {@code typ=order_view},
     * required claims, and expiration. Throws {@code 401 ORDER_VIEW_EXPIRED} on any failure.
     */
    public OrderViewClaims verify(String token) {
        if (token == null || token.isBlank()) {
            throw new ApiException(ErrorCode.ORDER_VIEW_EXPIRED, "Missing order-view token");
        }
        if (secretBytes == null) {
            initKey();
        }
        try {
            SignedJWT signedJwt = SignedJWT.parse(token);
            if (!JWSAlgorithm.HS256.equals(signedJwt.getHeader().getAlgorithm())) {
                throw new ApiException(ErrorCode.ORDER_VIEW_EXPIRED, "Invalid order-view token algorithm");
            }
            if (!signedJwt.verify(new MACVerifier(secretBytes))) {
                throw new ApiException(ErrorCode.ORDER_VIEW_EXPIRED, "Invalid order-view token signature");
            }

            JWTClaimsSet claims = signedJwt.getJWTClaimsSet();
            if (!EXPECTED_TYP.equals(claims.getStringClaim(CLAIM_TYP))) {
                throw new ApiException(ErrorCode.ORDER_VIEW_EXPIRED, "Invalid order-view token type");
            }

            Date exp = claims.getExpirationTime();
            if (exp == null || !exp.toInstant().isAfter(Instant.now(clock))) {
                throw new ApiException(ErrorCode.ORDER_VIEW_EXPIRED, "Order-view token has expired");
            }

            UUID sessionId = UUID.fromString(claims.getStringClaim(CLAIM_SID));
            UUID tenantId = UUID.fromString(claims.getStringClaim(CLAIM_TID));
            String jti = claims.getJWTID();
            if (jti == null || !jti.equals(jtiForSession(sessionId))) {
                throw new ApiException(ErrorCode.ORDER_VIEW_EXPIRED, "Invalid order-view token identifier");
            }
            return new OrderViewClaims(sessionId, tenantId, jti, exp.toInstant());
        } catch (ApiException ex) {
            throw ex;
        } catch (ParseException | JOSEException | IllegalArgumentException | NullPointerException ex) {
            throw new ApiException(ErrorCode.ORDER_VIEW_EXPIRED, "Invalid order-view token", ex);
        }
    }

    /**
     * Inspects the unverified {@code typ} claim purely to route between session credential verification
     * and order-view token verification inside the customer filter chain. Signature verification
     * still enforces HS256 and exact MAC checks immediately afterward.
     */
    public static String peekTokenType(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        try {
            return JWTParser.parse(token).getJWTClaimsSet().getStringClaim(CLAIM_TYP);
        } catch (Exception ex) {
            return null;
        }
    }

    public record OrderViewClaims(
            UUID sessionId,
            UUID tenantId,
            String jti,
            Instant expiresAt
    ) {
    }
}
