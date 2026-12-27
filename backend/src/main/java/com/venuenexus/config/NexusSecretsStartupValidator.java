package com.venuenexus.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

import java.util.ArrayList;
import java.util.List;

/**
 * Enforces fail-fast startup validation for Sprint 2 secrets and mock SMS restrictions
 * outside {@code local} and {@code test} profiles. Never logs or prints secret values.
 */
@Configuration
@EnableConfigurationProperties(NexusProperties.class)
public class NexusSecretsStartupValidator implements InitializingBean {

    private static final Logger log = LoggerFactory.getLogger(NexusSecretsStartupValidator.class);
    private static final int MIN_SECRET_LENGTH = 32;

    private final NexusProperties properties;
    private final Environment environment;

    public NexusSecretsStartupValidator(NexusProperties properties, Environment environment) {
        this.properties = properties;
        this.environment = environment;
    }

    @Override
    public void afterPropertiesSet() {
        validate();
    }

    public void validate() {
        boolean devOrTest = environment.acceptsProfiles(Profiles.of("local", "test"));
        if (devOrTest) {
            log.debug("Sprint 2 secret strictness relaxed for local/test profile.");
            return;
        }

        List<String> failures = new ArrayList<>();

        if (properties.getSms().getProvider() == NexusProperties.SmsProviderMode.MOCK
                || properties.getSms().isMockConsoleEnabled()) {
            failures.add("nexus.sms.provider=mock is forbidden outside local/test profiles (TRD TR-2-2)");
        }

        requireSecret("OTP_PEPPER (nexus.security.otp-pepper)", properties.getSecurity().getOtpPepper(), failures);
        requireSecret("MOBILE_ENC_KEY (nexus.security.mobile-enc-key)", properties.getSecurity().getMobileEncKey(), failures);
        requireSecret("NEXUS_SESSION_SIGNING_KEY (nexus.security.session-signing-key)",
                properties.getSecurity().getSessionSigningKey(), failures);
        requireSecret("NEXUS_SCAN_CONTEXT_SIGNING_KEY (nexus.security.scan-context-signing-key)",
                properties.getSecurity().getScanContextSigningKey(), failures);

        if (properties.getSms().getProvider() == NexusProperties.SmsProviderMode.PROVIDER) {
            requirePresent("SMS_API_KEY (nexus.sms.api-key)", properties.getSms().getApiKey(), failures);
        }

        if (properties.getStorage().getProvider() == NexusProperties.StorageProviderMode.MINIO) {
            requirePresent("MINIO_ACCESS_KEY (nexus.storage.minio-access-key)",
                    properties.getStorage().getMinioAccessKey(), failures);
            requirePresent("MINIO_SECRET_KEY (nexus.storage.minio-secret-key)",
                    properties.getStorage().getMinioSecretKey(), failures);
        }

        if (properties.getAi().getProvider() == NexusProperties.AiProviderMode.HTTP) {
            requirePresent("AI_PROVIDER_API_KEY (nexus.ai.api-key)", properties.getAi().getApiKey(), failures);
            requirePresent("nexus.ai.base-url", properties.getAi().getBaseUrl(), failures);
        }

        if (!failures.isEmpty()) {
            throw new IllegalStateException(
                    "Missing or weak required Sprint 2 configuration for non-local profile: "
                            + String.join("; ", failures));
        }
    }

    private void requireSecret(String label, String value, List<String> failures) {
        if (isMissingOrPlaceholder(value) || value.trim().length() < MIN_SECRET_LENGTH) {
            failures.add(label + " must be set and at least " + MIN_SECRET_LENGTH + " characters");
        }
    }

    private void requirePresent(String label, String value, List<String> failures) {
        if (isMissingOrPlaceholder(value)) {
            failures.add(label + " must be configured");
        }
    }

    private boolean isMissingOrPlaceholder(String value) {
        if (value == null || value.isBlank()) {
            return true;
        }
        String normalized = value.trim().toLowerCase();
        return normalized.startsWith("replace_with_")
                || normalized.startsWith("placeholder_")
                || normalized.contains("changeme")
                || normalized.contains("default-testing");
    }
}

