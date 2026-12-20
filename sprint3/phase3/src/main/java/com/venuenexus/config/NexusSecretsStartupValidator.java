package com.venuenexus.config;

import com.venuenexus.session.config.SessionProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Startup secret and provider validator extending Sprint 2 rules with Sprint 3 per-secret rules
 * (TRD §6, Task 02, T-CFG-01):
 * <ul>
 *     <li>{@code rzp_live_} in {@code RAZORPAY_KEY_ID} is refused in EVERY profile.</li>
 *     <li>Outside {@code local} and {@code test} profiles:
 *         <ul>
 *             <li>{@code nexus.payment.provider=fake} is refused.</li>
 *             <li>{@code ORDER_VIEW_SIGNING_KEY}, {@code AI_SERVICE_TOKEN}, {@code RAZORPAY_WEBHOOK_SECRET},
 *                 and {@code SESSION_CREDENTIAL_SIGNING_KEY} must each be at least 32 characters.</li>
 *             <li>When {@code nexus.payment.provider=razorpay}, {@code RAZORPAY_KEY_ID} must be present
 *                 and start with {@code rzp_test_} (no 32-char minimum), and {@code RAZORPAY_KEY_SECRET}
 *                 must be present.</li>
 *         </ul>
 *     </li>
 * </ul>
 * Never prints secret values in exceptions or logs; only variable names.
 */
@Configuration
@EnableConfigurationProperties({NexusSprint3Properties.class, SessionProperties.class})
public class NexusSecretsStartupValidator implements InitializingBean {

    private static final Logger log = LoggerFactory.getLogger(NexusSecretsStartupValidator.class);
    private static final int MIN_SECRET_LENGTH = 32;

    private final NexusSprint3Properties sprint3Properties;
    private final SessionProperties sessionProperties;
    private final Environment environment;

    public NexusSecretsStartupValidator(
            NexusSprint3Properties sprint3Properties,
            SessionProperties sessionProperties,
            Environment environment
    ) {
        this.sprint3Properties = sprint3Properties;
        this.sessionProperties = sessionProperties;
        this.environment = environment;
    }

    @Override
    public void afterPropertiesSet() {
        validate();
    }

    public void validate() {
        List<String> failures = new ArrayList<>();

        String keyId = sprint3Properties.getPayment().getRazorpayKeyId();
        if (keyId != null && keyId.trim().startsWith("rzp_live_")) {
            failures.add("RAZORPAY_KEY_ID must not use a live key (rzp_live_ is forbidden in every profile)");
        }

        boolean devOrTest = environment.acceptsProfiles(Profiles.of("local", "test"));
        if (devOrTest) {
            if (!failures.isEmpty()) {
                throw new IllegalStateException("Invalid Sprint 3 secret configuration: " + String.join("; ", failures));
            }
            log.debug("Non-production secret strictness relaxed for local/test profile.");
            return;
        }

        String paymentProvider = sprint3Properties.getPayment().getProvider();
        if ("fake".equalsIgnoreCase(paymentProvider != null ? paymentProvider.trim() : "")) {
            failures.add("nexus.payment.provider=fake is forbidden outside local/test profiles");
        }

        requireMinLengthSecret("SESSION_CREDENTIAL_SIGNING_KEY", sessionProperties.getCredentialSigningKey(), failures);
        requireMinLengthSecret("ORDER_VIEW_SIGNING_KEY", sessionProperties.getOrderViewSigningKey(), failures);
        requireMinLengthSecret("AI_SERVICE_TOKEN", sprint3Properties.getAi().getServiceToken(), failures);
        requireMinLengthSecret("RAZORPAY_WEBHOOK_SECRET", sprint3Properties.getPayment().getRazorpayWebhookSecret(), failures);

        if ("razorpay".equalsIgnoreCase(paymentProvider != null ? paymentProvider.trim() : "")) {
            if (isMissingOrPlaceholder(keyId)) {
                failures.add("RAZORPAY_KEY_ID must be non-empty");
            } else if (!keyId.trim().startsWith("rzp_test_")) {
                failures.add("RAZORPAY_KEY_ID must start with rzp_test_");
            }
            if (isMissingOrPlaceholder(sprint3Properties.getPayment().getRazorpayKeySecret())) {
                failures.add("RAZORPAY_KEY_SECRET must be non-empty");
            }
        }

        if (!failures.isEmpty()) {
            throw new IllegalStateException(
                    "Invalid Sprint 3 secret configuration: " + String.join("; ", failures));
        }
    }

    private static void requireMinLengthSecret(String envVarName, String value, List<String> failures) {
        if (isMissingOrPlaceholder(value)
                || value.trim().getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_LENGTH) {
            failures.add(envVarName + " must be set and at least " + MIN_SECRET_LENGTH + " characters");
        }
    }

    private static boolean isMissingOrPlaceholder(String value) {
        if (value == null || value.isBlank()) {
            return true;
        }
        String normalized = value.trim().toLowerCase();
        return normalized.startsWith("replace_with_")
                || normalized.startsWith("replace-with-")
                || normalized.startsWith("placeholder_")
                || normalized.contains("changeme");
    }
}
