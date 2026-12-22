package com.venuenexus.qr;

import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.config.ScanContextProperties;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.Base64;
import java.util.Objects;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Service;

/**
 * Issues and verifies signed, short-lived {@code scanContext} tokens handed out by public QR resolution.
 * Format: {@code base64url(payload) "." base64url(HMAC-SHA256(payload))} where payload is
 * {@code "v1|tid|vid|rid|qid|exp"}.
 */
@Service
public class ScanContextService {

    private static final String HMAC_SHA256 = "HmacSHA256";
    private static final int MIN_KEY_BYTES = 32;
    private static final int MAX_SCAN_CONTEXT_LENGTH = 1024;
    private static final byte[] DEV_TEST_FALLBACK_KEY =
            "dev-test-scan-context-signing-key-32b!".getBytes(StandardCharsets.UTF_8);

    private final byte[] key;
    private final int ttlSeconds;
    private final Clock clock;

    @Autowired
    public ScanContextService(
            ScanContextProperties properties,
            Environment environment,
            Clock clock) {
        Objects.requireNonNull(properties, "properties must not be null");
        Objects.requireNonNull(environment, "environment must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        this.ttlSeconds = properties.getScanContextTtlSeconds();

        boolean isDevOrTest = environment.acceptsProfiles(Profiles.of("local", "test"));
        this.key = resolveSigningKey(properties.getScanContextSigningKey(), isDevOrTest);
    }

    ScanContextService(ScanContextProperties properties, Clock clock) {
        Objects.requireNonNull(properties, "properties must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        this.ttlSeconds = properties.getScanContextTtlSeconds();
        this.key = resolveSigningKey(properties.getScanContextSigningKey(), false);
    }

    private static byte[] resolveSigningKey(String rawKey, boolean allowDevFallback) {
        if (rawKey == null || rawKey.isBlank()) {
            if (allowDevFallback) {
                return DEV_TEST_FALLBACK_KEY;
            }
            throw new IllegalStateException("NEXUS_SCAN_CONTEXT_SIGNING_KEY must be valid Base64 (>= 32 bytes)");
        }
        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(rawKey.trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException("NEXUS_SCAN_CONTEXT_SIGNING_KEY must be valid Base64", ex);
        }
        if (decoded.length < MIN_KEY_BYTES) {
            throw new IllegalStateException("NEXUS_SCAN_CONTEXT_SIGNING_KEY must decode to at least 32 bytes");
        }
        return decoded;
    }

    public String issue(UUID tenantId, UUID venueId, UUID resourceId, UUID qrCredentialId) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(venueId, "venueId must not be null");
        Objects.requireNonNull(resourceId, "resourceId must not be null");
        Objects.requireNonNull(qrCredentialId, "qrCredentialId must not be null");

        long exp = clock.instant().getEpochSecond() + ttlSeconds;
        String payload = "v1|" + tenantId + "|" + venueId + "|" + resourceId + "|" + qrCredentialId + "|" + exp;
        byte[] payloadBytes = payload.getBytes(StandardCharsets.UTF_8);
        Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();
        return encoder.encodeToString(payloadBytes) + "." + encoder.encodeToString(hmacSha256(payloadBytes));
    }

    public ScanClaims verify(String scanContext) {
        if (scanContext == null || scanContext.isBlank() || scanContext.length() > MAX_SCAN_CONTEXT_LENGTH) {
            throw new ApiException(ErrorCode.SCAN_CONTEXT_INVALID);
        }
        String[] parts = scanContext.split("\\.");
        if (parts.length != 2) {
            throw new ApiException(ErrorCode.SCAN_CONTEXT_INVALID);
        }
        try {
            Base64.Decoder decoder = Base64.getUrlDecoder();
            byte[] payloadBytes = decoder.decode(parts[0]);
            byte[] signature = decoder.decode(parts[1]);
            byte[] expected = hmacSha256(payloadBytes);
            if (!MessageDigest.isEqual(expected, signature)) {
                throw new ApiException(ErrorCode.SCAN_CONTEXT_INVALID);
            }
            String[] fields = new String(payloadBytes, StandardCharsets.UTF_8).split("\\|");
            if (fields.length != 6 || !"v1".equals(fields[0])) {
                throw new ApiException(ErrorCode.SCAN_CONTEXT_INVALID);
            }
            long exp = Long.parseLong(fields[5]);
            if (clock.instant().getEpochSecond() >= exp) {
                throw new ApiException(ErrorCode.SCAN_CONTEXT_INVALID);
            }
            return new ScanClaims(
                    UUID.fromString(fields[1]),
                    UUID.fromString(fields[2]),
                    UUID.fromString(fields[3]),
                    UUID.fromString(fields[4]),
                    exp);
        } catch (IllegalArgumentException ex) {
            throw new ApiException(ErrorCode.SCAN_CONTEXT_INVALID, ErrorCode.SCAN_CONTEXT_INVALID.getDefaultMessage(), ex);
        }
    }

    private byte[] hmacSha256(byte[] payload) {
        try {
            Mac mac = Mac.getInstance(HMAC_SHA256);
            mac.init(new SecretKeySpec(key, HMAC_SHA256));
            return mac.doFinal(payload);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("HMAC-SHA256 calculation failed", ex);
        }
    }
}
