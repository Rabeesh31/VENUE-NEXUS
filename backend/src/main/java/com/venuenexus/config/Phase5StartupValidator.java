package com.venuenexus.config;

import com.venuenexus.common.security.CryptoProperties;
import com.venuenexus.config.SmsProperties.SmsProviderMode;
import com.venuenexus.config.StorageProperties.StorageProviderMode;
import java.net.URI;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

/**
 * Fail-fast startup validator for Phase 5 security-sensitive configuration outside {@code local} and {@code test}
 * profiles. Never logs or embeds secret values in exception messages.
 */
@Component
public class Phase5StartupValidator implements InitializingBean {

    private static final Logger log = LoggerFactory.getLogger(Phase5StartupValidator.class);
    private static final int MIN_PEPPER_LENGTH = 32;
    private static final int MIN_SIGNING_KEY_BYTES = 32;
    private static final int MIN_AES_KEY_BYTES = 32;
    private static final int MIN_MINIO_SECRET_LENGTH = 8;
    private static final String DEV_AES_KEY_PLACEHOLDER = "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=";

    private final CryptoProperties cryptoProperties;
    private final ScanContextProperties scanContextProperties;
    private final SmsProperties smsProperties;
    private final StorageProperties storageProperties;
    private final RedisKeyProperties redisKeyProperties;
    private final Environment environment;

    public Phase5StartupValidator(
            CryptoProperties cryptoProperties,
            ScanContextProperties scanContextProperties,
            SmsProperties smsProperties,
            StorageProperties storageProperties,
            RedisKeyProperties redisKeyProperties,
            Environment environment) {
        this.cryptoProperties = cryptoProperties;
        this.scanContextProperties = scanContextProperties;
        this.smsProperties = smsProperties;
        this.storageProperties = storageProperties;
        this.redisKeyProperties = redisKeyProperties;
        this.environment = environment;
    }

    @Override
    public void afterPropertiesSet() {
        validate();
    }

    public void validate() {
        if (environment.acceptsProfiles(Profiles.of("local", "test"))) {
            log.debug("Relaxed Phase 5 startup secret validation enabled for local/test profile.");
            return;
        }

        List<String> failures = new ArrayList<>();

        validateCryptoAndSigningKeys(failures);
        validateSms(failures);
        validateRedis(failures);
        validateStorage(failures);

        if (!failures.isEmpty()) {
            throw new IllegalStateException(
                    "Invalid or missing Phase 5 production configuration: " + String.join("; ", failures));
        }
    }

    private void validateCryptoAndSigningKeys(List<String> failures) {
        requireMinLengthSecret("OTP_PEPPER (nexus.security.otp-pepper)",
                cryptoProperties.getOtpPepper(), MIN_PEPPER_LENGTH, failures);
        requireMinLengthSecret("MOBILE_HASH_PEPPER (nexus.security.mobile-hash-pepper)",
                cryptoProperties.getMobileHashPepper(), MIN_PEPPER_LENGTH, failures);
        requireBase64Key("MOBILE_ENC_KEY (nexus.security.mobile-encryption-key)",
                cryptoProperties.getMobileEncryptionKey(), MIN_AES_KEY_BYTES, true, failures);
        requireBase64Key("NEXUS_SCAN_CONTEXT_SIGNING_KEY (nexus.security.scan-context-signing-key)",
                scanContextProperties.getScanContextSigningKey(), MIN_SIGNING_KEY_BYTES, false, failures);
        String sessionSigningKey = environment.getProperty("nexus.session.credential-signing-key");
        if (isMissingOrPlaceholder(sessionSigningKey)
                || sessionSigningKey.trim().getBytes(java.nio.charset.StandardCharsets.UTF_8).length < MIN_SIGNING_KEY_BYTES) {
            failures.add("SESSION_CREDENTIAL_SIGNING_KEY (nexus.session.credential-signing-key) must be configured with at least "
                    + MIN_SIGNING_KEY_BYTES + " bytes");
        }
    }

    private void validateSms(List<String> failures) {
        if (smsProperties.getProvider() == SmsProviderMode.MOCK || smsProperties.isMockConsoleEnabled()) {
            failures.add("nexus.sms.provider=mock and mock-console-enabled=true are forbidden outside local/test profiles");
            return;
        }
        if (smsProperties.getProvider() == SmsProviderMode.PROVIDER) {
            requireHttpUri("NEXUS_SMS_API_URL (nexus.sms.api-url)", smsProperties.getApiUrl(), failures);
            requirePresent("SMS_API_KEY (nexus.sms.api-key)", smsProperties.getApiKey(), failures);
        }
    }

    private void validateRedis(List<String> failures) {
        String host = environment.getProperty("spring.data.redis.host");
        if (host == null || host.isBlank()) {
            failures.add("REDIS_HOST (spring.data.redis.host) must be configured");
        }
        String portRaw = environment.getProperty("spring.data.redis.port", "6379");
        try {
            int port = Integer.parseInt(portRaw.trim());
            if (port < 1 || port > 65535) {
                failures.add("REDIS_PORT (spring.data.redis.port) must be between 1 and 65535");
            }
        } catch (NumberFormatException ex) {
            failures.add("REDIS_PORT (spring.data.redis.port) must be a valid integer");
        }
        if (redisKeyProperties.getKeyPrefix() == null || redisKeyProperties.getKeyPrefix().isBlank()) {
            failures.add("NEXUS_REDIS_KEY_PREFIX (nexus.redis.key-prefix) must not be blank");
        }
    }

    private void validateStorage(List<String> failures) {
        if (storageProperties.getProvider() == StorageProviderMode.MINIO) {
            requireHttpUri("MINIO_ENDPOINT (nexus.storage.minio-endpoint)",
                    storageProperties.getMinioEndpoint(), failures);
            String publicEndpoint = storageProperties.getMinioPublicEndpoint();
            if (publicEndpoint != null && !publicEndpoint.isBlank()) {
                requireHttpUri("MINIO_PUBLIC_ENDPOINT (nexus.storage.minio-public-endpoint)",
                        publicEndpoint, failures);
            }
            requirePresent("MINIO_ACCESS_KEY (nexus.storage.minio-access-key)",
                    storageProperties.getMinioAccessKey(), failures);
            requireMinLengthSecret("MINIO_SECRET_KEY (nexus.storage.minio-secret-key)",
                    storageProperties.getMinioSecretKey(), MIN_MINIO_SECRET_LENGTH, failures);
        } else if (storageProperties.getProvider() == StorageProviderMode.LOCAL
                && (storageProperties.getLocalBasePath() == null || storageProperties.getLocalBasePath().isBlank())) {
            failures.add("NEXUS_STORAGE_LOCAL_PATH (nexus.storage.local-base-path) must not be blank");
        }
    }

    private void requireMinLengthSecret(String label, String value, int minLength, List<String> failures) {
        if (isMissingOrPlaceholder(value) || value.trim().length() < minLength) {
            failures.add(label + " must be configured with at least " + minLength + " characters");
        }
    }

    private void requirePresent(String label, String value, List<String> failures) {
        if (isMissingOrPlaceholder(value)) {
            failures.add(label + " must be configured");
        }
    }

    private void requireBase64Key(String label, String value, int minBytes, boolean exactBytes, List<String> failures) {
        if (isMissingOrPlaceholder(value) || DEV_AES_KEY_PLACEHOLDER.equals(value.trim())) {
            failures.add(label + " must be configured as a non-default Base64 key");
            return;
        }
        try {
            byte[] decoded = Base64.getDecoder().decode(value.trim());
            boolean valid = exactBytes ? decoded.length == minBytes : decoded.length >= minBytes;
            if (!valid) {
                failures.add(label + " must decode to " + (exactBytes ? "exactly " : "at least ") + minBytes + " bytes");
            }
        } catch (IllegalArgumentException ex) {
            failures.add(label + " must be valid Base64");
        }
    }

    private void requireHttpUri(String label, String value, List<String> failures) {
        if (isMissingOrPlaceholder(value)) {
            failures.add(label + " must be configured");
            return;
        }
        try {
            URI uri = URI.create(value.trim());
            String scheme = uri.getScheme();
            if (scheme == null || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))
                    || uri.getHost() == null || uri.getHost().isBlank()) {
                failures.add(label + " must be a valid http(s) URL");
            }
        } catch (IllegalArgumentException ex) {
            failures.add(label + " must be a valid http(s) URL");
        }
    }

    private boolean isMissingOrPlaceholder(String value) {
        if (value == null || value.isBlank()) {
            return true;
        }
        String normalized = value.trim().toLowerCase();
        return normalized.startsWith("replace_with_")
                || normalized.startsWith("placeholder_")
                || normalized.startsWith("local-dev-")
                || normalized.contains("changeme")
                || normalized.contains("default-testing");
    }
}
