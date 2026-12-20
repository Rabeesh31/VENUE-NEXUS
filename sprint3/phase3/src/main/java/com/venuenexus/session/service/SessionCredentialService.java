package com.venuenexus.session.service;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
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
import java.util.Date;
import java.util.Objects;
import java.util.UUID;

/**
 * Issues and verifies HS256 signed customer session credentials using Nimbus JOSE.
 *
 * <p>Requires {@code SESSION_CREDENTIAL_SIGNING_KEY} (at least 32 bytes) on startup outside the {@code test} profile.
 */
@Service
public class SessionCredentialService implements SessionCredentialIssuer {

    public static final String CLAIM_SID = "sid";
    public static final String CLAIM_TID = "tid";
    public static final String CLAIM_RID = "rid";
    public static final String CLAIM_TYP = "typ";
    public static final String EXPECTED_TYP = "session";
    private static final int MIN_KEY_BYTES = 32;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final SessionProperties properties;
    private final Environment environment;
    private final Clock clock;
    private byte[] secretBytes;

    public SessionCredentialService(
            SessionProperties properties,
            Environment environment,
            Clock clock
    ) {
        this.properties = properties;
        this.environment = environment;
        this.clock = clock;
    }

    @PostConstruct
    void initKey() {
        String rawKey = properties.getCredentialSigningKey();
        byte[] bytes = rawKey == null ? new byte[0] : rawKey.getBytes(StandardCharsets.UTF_8);
        boolean isTestProfile = environment.acceptsProfiles(Profiles.of("test"));

        if (bytes.length < MIN_KEY_BYTES) {
            if (!isTestProfile) {
                throw new IllegalStateException(
                        "SESSION_CREDENTIAL_SIGNING_KEY must be configured with at least 32 bytes outside the test profile"
                );
            }
            // Ephemeral key only generated inside the test profile when property is omitted.
            byte[] generated = new byte[MIN_KEY_BYTES];
            SECURE_RANDOM.nextBytes(generated);
            bytes = generated;
        }
        this.secretBytes = bytes;
    }

    @Override
    public String issue(UUID sessionId, UUID tenantId, UUID resourceId, Instant expiresAt) {
        Objects.requireNonNull(sessionId, "sessionId must not be null");
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(resourceId, "resourceId must not be null");
        Objects.requireNonNull(expiresAt, "expiresAt must not be null");

        Instant now = Instant.now(clock);
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .claim(CLAIM_SID, sessionId.toString())
                .claim(CLAIM_TID, tenantId.toString())
                .claim(CLAIM_RID, resourceId.toString())
                .claim(CLAIM_TYP, EXPECTED_TYP)
                .issueTime(Date.from(now))
                .expirationTime(Date.from(expiresAt))
                .build();

        try {
            SignedJWT signedJwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
            signedJwt.sign(new MACSigner(secretBytes));
            return signedJwt.serialize();
        } catch (JOSEException ex) {
            throw new IllegalStateException("Failed to sign session credential", ex);
        }
    }

    public CredentialClaims verify(String token) {
        if (token == null || token.isBlank()) {
            throw new ApiException(ErrorCode.SESSION_EXPIRED, "Missing session credential");
        }
        try {
            SignedJWT signedJwt = SignedJWT.parse(token);
            if (!JWSAlgorithm.HS256.equals(signedJwt.getHeader().getAlgorithm())) {
                throw new ApiException(ErrorCode.SESSION_EXPIRED, "Invalid session credential algorithm");
            }
            if (!signedJwt.verify(new MACVerifier(secretBytes))) {
                throw new ApiException(ErrorCode.SESSION_EXPIRED, "Invalid session credential signature");
            }

            JWTClaimsSet claims = signedJwt.getJWTClaimsSet();
            String typ = claims.getStringClaim(CLAIM_TYP);
            if (!EXPECTED_TYP.equals(typ)) {
                throw new ApiException(ErrorCode.SESSION_EXPIRED, "Invalid session credential type");
            }

            Date exp = claims.getExpirationTime();
            if (exp == null || !exp.toInstant().isAfter(Instant.now(clock))) {
                throw new ApiException(ErrorCode.SESSION_EXPIRED, "Session credential expired");
            }

            UUID sessionId = UUID.fromString(claims.getStringClaim(CLAIM_SID));
            UUID tenantId = UUID.fromString(claims.getStringClaim(CLAIM_TID));
            UUID resourceId = UUID.fromString(claims.getStringClaim(CLAIM_RID));
            return new CredentialClaims(sessionId, tenantId, resourceId, exp.toInstant());
        } catch (ApiException ex) {
            throw ex;
        } catch (ParseException | JOSEException | IllegalArgumentException | NullPointerException ex) {
            throw new ApiException(ErrorCode.SESSION_EXPIRED, "Invalid session credential", ex);
        }
    }

    public record CredentialClaims(
            UUID sessionId,
            UUID tenantId,
            UUID resourceId,
            Instant expiresAt
    ) {
    }
}
