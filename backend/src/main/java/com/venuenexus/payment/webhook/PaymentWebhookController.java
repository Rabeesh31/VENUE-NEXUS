package com.venuenexus.payment.webhook;

import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.config.NexusSprint3Properties;
import com.venuenexus.payment.entity.PaymentProviderType;
import com.venuenexus.payment.entity.WebhookOutcome;
import com.venuenexus.platform.metrics.NexusMetrics;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.Objects;

/**
 * Public Razorpay webhook endpoint verifying HMAC-SHA256 on raw request bytes prior to JSON parsing.
 */
@RestController
@RequestMapping("/api/v1/public/webhooks")
public class PaymentWebhookController {

    private static final Logger log = LoggerFactory.getLogger(PaymentWebhookController.class);
    private static final String DEDUPE_PREFIX = "webhook:dedupe:";

    private final WebhookSignatureVerifier signatureVerifier;
    private final PaymentWebhookConsumer webhookConsumer;
    private final StringRedisTemplate redisTemplate;
    private final NexusSprint3Properties properties;
    private final NexusMetrics metrics;

    public PaymentWebhookController(
            WebhookSignatureVerifier signatureVerifier,
            PaymentWebhookConsumer webhookConsumer,
            ObjectProvider<StringRedisTemplate> redisTemplateProvider,
            NexusSprint3Properties properties,
            NexusMetrics metrics
    ) {
        this.signatureVerifier = Objects.requireNonNull(signatureVerifier);
        this.webhookConsumer = Objects.requireNonNull(webhookConsumer);
        this.redisTemplate = redisTemplateProvider != null ? redisTemplateProvider.getIfAvailable() : null;
        this.properties = Objects.requireNonNull(properties);
        this.metrics = Objects.requireNonNull(metrics);
    }

    @PostMapping("/razorpay")
    public ResponseEntity<Map<String, Object>> receiveRazorpayWebhook(
            HttpServletRequest request,
            @RequestHeader(value = "X-Razorpay-Signature", required = false) String signature,
            @RequestHeader(value = "X-Razorpay-Event-Id", required = false) String eventIdHeader
    ) {
        Instant start = Instant.now();
        byte[] rawBody;
        try {
            rawBody = request.getInputStream().readAllBytes();
        } catch (IOException ex) {
            throw new ApiException(ErrorCode.MALFORMED_REQUEST, "Unable to read webhook request body");
        }

        if (!signatureVerifier.isValid(rawBody, signature)) {
            metrics.recordWebhookReceived("invalid_signature");
            throw new ApiException(ErrorCode.WEBHOOK_SIGNATURE_INVALID, "Webhook signature verification failed");
        }

        String providerEventId = (eventIdHeader != null && !eventIdHeader.isBlank())
                ? eventIdHeader.trim()
                : sha256Hex(rawBody);
        if (providerEventId.length() > 80) {
            providerEventId = sha256Hex(providerEventId.getBytes(StandardCharsets.UTF_8));
        }

        if (isRedisDuplicate(providerEventId)) {
            metrics.recordWebhookReceived("duplicate");
            metrics.recordWebhookIngressLatency(Duration.between(start, Instant.now()));
            return ResponseEntity.ok(Map.of(
                    "status", "duplicate",
                    "eventId", providerEventId
            ));
        }

        WebhookOutcome outcome = webhookConsumer.consume(new PaymentWebhookConsumer.RawWebhookEnvelope(
                providerEventId,
                PaymentProviderType.RAZORPAY,
                Base64.getEncoder().encodeToString(rawBody),
                signature
        ));

        metrics.recordWebhookIngressLatency(Duration.between(start, Instant.now()));
        return ResponseEntity.ok(Map.of(
                "status", outcome.name().toLowerCase(),
                "eventId", providerEventId
        ));
    }

    private boolean isRedisDuplicate(String eventId) {
        if (redisTemplate == null) {
            return false;
        }
        var ops = redisTemplate.opsForValue();
        if (ops == null) {
            return false;
        }
        Duration ttl = Duration.ofHours(Math.max(1, properties.getWebhook().getDedupeTtlHours()));
        try {
            Boolean acquired = ops.setIfAbsent(DEDUPE_PREFIX + eventId, "1", ttl);
            return Boolean.FALSE.equals(acquired);
        } catch (DataAccessException ex) {
            log.warn("Redis webhook dedupe unavailable; falling back to DB unique constraint: {}",
                    ex.getClass().getSimpleName());
            return false;
        }
    }

    private static String sha256Hex(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }
}
