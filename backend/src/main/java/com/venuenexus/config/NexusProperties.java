package com.venuenexus.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Validated typed configuration for Sprint 2 platform services under {@code nexus.*}.
 * Defaults align with Sprint 2 TRD §6; unsourced fields are marked PROPOSED in
 * {@code docs/sprint2-rule-freeze.md} and {@code docs/open-decisions.md}.
 */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "nexus")
public class NexusProperties {

    @Valid
    @NotNull
    private OtpProperties otp = new OtpProperties();

    @Valid
    @NotNull
    private SessionProperties session = new SessionProperties();

    @Valid
    @NotNull
    private SmsProperties sms = new SmsProperties();

    @Valid
    @NotNull
    private EventsProperties events = new EventsProperties();

    @Valid
    @NotNull
    private StorageProperties storage = new StorageProperties();

    @Valid
    @NotNull
    private SecuritySecretsProperties security = new SecuritySecretsProperties();

    @Valid
    @NotNull
    private RedisKeyProperties redis = new RedisKeyProperties();

    @Valid
    @NotNull
    private AiProperties ai = new AiProperties();

    @Getter
    @Setter
    public static class OtpProperties {
        @Min(4)
        @Max(8)
        private int length = 6;

        @Min(60)
        private int ttlSeconds = 300;

        @Min(1)
        @Max(10)
        private int maxAttempts = 3;

        @Min(10)
        private int resendCooldownSeconds = 30;

        @Min(1)
        private int maxSendsPerNumberPerHour = 3;

        /** PROPOSED — not specified numerically in TRD §6. */
        @Min(1)
        private int maxSendsPerResourcePerHour = 20;

        /** PROPOSED — core-level fallback rate limit per IP per minute. */
        @Min(1)
        private int maxRequestsPerIpPerMinute = 10;

        /** PROPOSED — core-level rate limit per device hash per hour. */
        @Min(1)
        private int maxRequestsPerDevicePerHour = 10;

        /** PROPOSED from UI/UX §3.3 ("Try again in 15 minutes"). */
        @Min(1)
        private int lockoutMinutes = 15;
    }

    @Getter
    @Setter
    public static class SessionProperties {
        @Min(1)
        private int idleTimeoutMinutes = 15;

        @Min(1)
        private int pendingConfirmationTimeoutMinutes = 10;

        @Min(1)
        private int absoluteTimeoutHours = 6;

        @Min(5)
        private int activityThrottleSeconds = 30;
    }

    @Getter
    @Setter
    public static class SmsProperties {
        @NotNull
        private SmsProviderMode provider = SmsProviderMode.MOCK;

        private String apiUrl = "";
        private String apiKey = "";
        private String senderId = "";
        private String dltTemplateId = "";
        private String templateText = "Your {brand} code is {otp}. It expires in 5 minutes. Do not share it.";

        @Min(1)
        private int timeoutSeconds = 5;

        @Min(0)
        @Max(3)
        private int maxRetries = 1;

        /** Restricts mock OTP exposure to local/test profiles per TRD TR-2-2. */
        private boolean mockConsoleEnabled = false;
    }

    public enum SmsProviderMode {
        MOCK,
        PROVIDER
    }

    @Getter
    @Setter
    public static class EventsProperties {
        private boolean relayEnabled = true;

        @Min(100)
        private long relayIntervalMs = 1000L;

        @Min(1)
        @Max(500)
        private int relayBatchSize = 100;

        /** PROPOSED bounded retry cap before marking FAILED. */
        @Min(1)
        @Max(20)
        private int maxAttempts = 5;

        /** PROPOSED initial backoff seconds for outbox retries. */
        @Min(1)
        private long initialBackoffSeconds = 2L;

        /** PROPOSED max backoff seconds for outbox retries. */
        @Min(1)
        private long maxBackoffSeconds = 60L;

        @NotBlank
        private String sessionsTopic = "venue-nexus.sessions.v1";

        @NotBlank
        private String ordersTopic = "venue-nexus.orders.v1";

        private boolean kafkaEnabled = false;
    }

    @Getter
    @Setter
    public static class StorageProperties {
        @NotNull
        private StorageProviderMode provider = StorageProviderMode.LOCAL;

        @Min(1)
        private int presignTtlMinutes = 15;

        @NotBlank
        private String qrSheetsBucket = "qr-sheets";

        private String minioEndpoint = "http://127.0.0.1:9000";
        private String minioAccessKey = "";
        private String minioSecretKey = "";
        private String localBasePath = "./data/object-store";
    }

    public enum StorageProviderMode {
        MINIO,
        LOCAL
    }

    @Getter
    @Setter
    public static class SecuritySecretsProperties {
        private String otpPepper = "";
        private String mobileEncKey = "";
        /** PROPOSED under S2-OI-07. */
        private String sessionSigningKey = "";
        /** PROPOSED under S2-OI-07. */
        private String scanContextSigningKey = "";

        @Min(1)
        private int scanContextTtlMinutes = 10;
    }

    @Getter
    @Setter
    public static class RedisKeyProperties {
        @NotBlank
        private String keyPrefix = "nexus:s2";
    }

    @Getter
    @Setter
    public static class AiProperties {
        @NotNull
        private AiProviderMode provider = AiProviderMode.NONE;

        private String baseUrl = "";
        private String apiKey = "";

        @Min(100)
        private int timeoutMs = 2000;

        private boolean recommendationsEnabled = false;
        private boolean chatbotEnabled = false;
        private boolean routingEnabled = false;
    }

    public enum AiProviderMode {
        NONE,
        HTTP
    }
}

