package com.venuenexus.payment.webhook;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.payment.entity.Payment;
import com.venuenexus.payment.entity.PaymentProviderType;
import com.venuenexus.payment.entity.WebhookEvent;
import com.venuenexus.payment.entity.WebhookOutcome;
import com.venuenexus.payment.repository.PaymentRepository;
import com.venuenexus.payment.repository.WebhookEventRepository;
import com.venuenexus.payment.service.PaymentService;
import com.venuenexus.platform.metrics.NexusMetrics;
import com.venuenexus.port.RefundWebhookPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Re-verifies raw webhook HMAC signatures, deduplicates events via {@code webhook_event},
 * dispatches payment/refund transitions safely, and never logs raw bodies or customer PII.
 */
@Component
public class PaymentWebhookConsumer {

    private static final Logger log = LoggerFactory.getLogger(PaymentWebhookConsumer.class);

    private final WebhookSignatureVerifier signatureVerifier;
    private final WebhookEventRepository webhookEventRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentService paymentService;
    private final RefundWebhookPort refundWebhookPort;
    private final NexusMetrics metrics;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public PaymentWebhookConsumer(
            WebhookSignatureVerifier signatureVerifier,
            WebhookEventRepository webhookEventRepository,
            PaymentRepository paymentRepository,
            PaymentService paymentService,
            ObjectProvider<RefundWebhookPort> refundWebhookPortProvider,
            NexusMetrics metrics,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this.signatureVerifier = Objects.requireNonNull(signatureVerifier);
        this.webhookEventRepository = Objects.requireNonNull(webhookEventRepository);
        this.paymentRepository = Objects.requireNonNull(paymentRepository);
        this.paymentService = Objects.requireNonNull(paymentService);
        this.refundWebhookPort = refundWebhookPortProvider != null ? refundWebhookPortProvider.getIfAvailable() : null;
        this.metrics = Objects.requireNonNull(metrics);
        this.objectMapper = Objects.requireNonNull(objectMapper);
        this.clock = Objects.requireNonNull(clock);
    }

    public record RawWebhookEnvelope(
            String providerEventId,
            PaymentProviderType provider,
            String rawBodyBase64,
            String signature
    ) {
    }

    @Transactional
    public WebhookOutcome consume(RawWebhookEnvelope envelope) {
        if (envelope == null || envelope.rawBodyBase64() == null || envelope.providerEventId() == null) {
            throw new ApiException(ErrorCode.WEBHOOK_SIGNATURE_INVALID, "Invalid webhook envelope");
        }

        byte[] rawBytes;
        try {
            rawBytes = Base64.getDecoder().decode(envelope.rawBodyBase64());
        } catch (IllegalArgumentException ex) {
            throw new ApiException(ErrorCode.WEBHOOK_SIGNATURE_INVALID, "Malformed webhook payload");
        }

        if (!signatureVerifier.isValid(rawBytes, envelope.signature())) {
            metrics.recordWebhookReceived("invalid_signature");
            throw new ApiException(ErrorCode.WEBHOOK_SIGNATURE_INVALID, "Webhook signature verification failed");
        }

        JsonNode root;
        try {
            root = objectMapper.readTree(rawBytes);
        } catch (Exception ex) {
            metrics.recordWebhookFailed();
            throw new ApiException(ErrorCode.MALFORMED_REQUEST, "Malformed webhook JSON");
        }

        String eventType = text(root, "event");
        if (eventType == null || eventType.isBlank()) {
            eventType = "unknown";
        }
        PaymentProviderType providerType = envelope.provider() != null ? envelope.provider() : PaymentProviderType.RAZORPAY;

        Optional<WebhookEvent> existing = webhookEventRepository.findByProviderAndProviderEventId(
                providerType, envelope.providerEventId());
        if (existing.isPresent()) {
            metrics.recordWebhookReceived("duplicate");
            return existing.get().getOutcome();
        }

        OffsetDateTime now = OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC);
        WebhookEvent event;
        try {
            event = webhookEventRepository.save(WebhookEvent.builder()
                    .provider(providerType)
                    .providerEventId(envelope.providerEventId())
                    .eventType(eventType)
                    .receivedAt(now)
                    .outcome(WebhookOutcome.RECEIVED)
                    .build());
        } catch (DataIntegrityViolationException duplicate) {
            metrics.recordWebhookReceived("duplicate");
            return WebhookOutcome.APPLIED;
        }

        WebhookOutcome outcome;
        try {
            outcome = dispatch(providerType, eventType, root);
            event.setOutcome(outcome);
            event.setProcessedAt(OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC));
            webhookEventRepository.save(event);
            metrics.recordWebhookReceived(outcome == WebhookOutcome.IGNORED ? "ignored" : "accepted");
            return outcome;
        } catch (RuntimeException ex) {
            event.setOutcome(WebhookOutcome.FAILED);
            event.setProcessedAt(OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC));
            webhookEventRepository.save(event);
            metrics.recordWebhookFailed();
            metrics.recordWebhookReceived("failed");
            log.warn("Webhook consumer processing failed safely [provider={}, eventId={}, eventType={}]: {}",
                    providerType, envelope.providerEventId(), eventType, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    private WebhookOutcome dispatch(PaymentProviderType providerType, String eventType, JsonNode root) {
        JsonNode payload = root.path("payload");
        JsonNode paymentEntity = payload.path("payment").path("entity");
        JsonNode refundEntity = payload.path("refund").path("entity");

        return switch (eventType) {
            case "payment.authorized", "payment.captured", "payment.failed" -> {
                String providerPaymentId = text(paymentEntity, "id");
                String providerOrderId = text(paymentEntity, "order_id");
                paymentService.applyWebhookPaymentEvent(providerType, eventType, providerOrderId, providerPaymentId);
                yield WebhookOutcome.APPLIED;
            }
            case "refund.processed", "refund.failed" -> {
                if (refundWebhookPort != null) {
                    String providerRefundId = text(refundEntity, "id");
                    String providerPaymentId = text(refundEntity, "payment_id");
                    UUID tenantId = resolveTenantForProviderPayment(providerType, providerPaymentId);
                    if (tenantId == null && providerType == PaymentProviderType.RAZORPAY) {
                        tenantId = resolveTenantForProviderPayment(PaymentProviderType.FAKE, providerPaymentId);
                    }
                    if (tenantId != null) {
                        if ("refund.processed".equals(eventType)) {
                            refundWebhookPort.handleRefundProcessed(tenantId, providerRefundId, providerPaymentId);
                        } else {
                            refundWebhookPort.handleRefundFailed(
                                    tenantId, providerRefundId, providerPaymentId, "Provider reported refund failure");
                        }
                    }
                }
                yield WebhookOutcome.APPLIED;
            }
            default -> WebhookOutcome.IGNORED;
        };
    }

    private UUID resolveTenantForProviderPayment(PaymentProviderType providerType, String providerPaymentId) {
        if (providerPaymentId == null || providerPaymentId.isBlank()) {
            return null;
        }
        return paymentRepository.findByProviderAndProviderPaymentId(providerType, providerPaymentId)
                .map(Payment::getTenantId)
                .orElse(null);
    }

    private static String text(JsonNode node, String field) {
        return node != null && node.hasNonNull(field) ? node.get(field).asText() : null;
    }
}
