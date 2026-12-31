package com.venuenexus.payment.adapter;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.venuenexus.audit.model.AuditEvent;
import com.venuenexus.audit.model.AuditEventType;
import com.venuenexus.audit.service.AuditLogService;
import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.common.filter.TraceIdFilter;
import com.venuenexus.payment.entity.Payment;
import com.venuenexus.payment.entity.PaymentStatus;
import com.venuenexus.payment.repository.PaymentRepository;
import com.venuenexus.platform.entity.OutboxEvent;
import com.venuenexus.platform.repository.OutboxEventRepository;
import com.venuenexus.port.CheckoutInvalidationPort;
import com.venuenexus.security.context.ScopeContext;
import com.venuenexus.security.context.TenantContext;
import com.venuenexus.session.service.CustomerSessionContext;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Payment-module adapter for {@link CheckoutInvalidationPort} (BR-S3-03).
 *
 * <p>Joins the caller's database transaction while the caller holds the session row lock and
 * cancels any open {@code CREATED} checkout, writing matching audit and transactional outbox entries.
 * Never cancels {@code PROCESSING} payments.
 */
@Component
public class CheckoutInvalidationAdapter implements CheckoutInvalidationPort {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final PaymentRepository paymentRepository;
    private final AuditLogService auditLogService;
    private final OutboxEventRepository outboxEventRepository;
    private final Clock clock;

    public CheckoutInvalidationAdapter(
            PaymentRepository paymentRepository,
            AuditLogService auditLogService,
            OutboxEventRepository outboxEventRepository,
            Clock clock
    ) {
        this.paymentRepository = Objects.requireNonNull(paymentRepository, "paymentRepository must not be null");
        this.auditLogService = Objects.requireNonNull(auditLogService, "auditLogService must not be null");
        this.outboxEventRepository = Objects.requireNonNull(outboxEventRepository, "outboxEventRepository must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    @Override
    @Transactional
    public void invalidateCreated(UUID tenantId, UUID sessionId) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(sessionId, "sessionId must not be null");
        assertTenantContextMatches(tenantId);

        List<Payment> openCreated = paymentRepository.lockByTenantIdAndSessionIdAndStatus(
                tenantId, sessionId, PaymentStatus.CREATED);
        if (openCreated.isEmpty()) {
            return;
        }

        Instant now = clock.instant();
        OffsetDateTime utcNow = OffsetDateTime.ofInstant(now, ZoneOffset.UTC);
        String traceId = TraceIdFilter.getCurrentTraceId();

        for (Payment payment : openCreated) {
            if (payment.getStatus() != PaymentStatus.CREATED || !tenantId.equals(payment.getTenantId())) {
                continue;
            }
            payment.setStatus(PaymentStatus.CANCELLED);
            payment.setStatusChangedAt(utcNow);
            Payment saved = paymentRepository.save(payment);

            Map<String, Object> auditDetails = Map.of(
                    "paymentId", saved.getId().toString(),
                    "sessionId", sessionId.toString(),
                    "venueId", saved.getVenueId().toString(),
                    "reason", "CHECKOUT_INVALIDATED"
            );
            auditLogService.record(AuditEvent.success(
                    tenantId,
                    null,
                    AuditEventType.PAYMENT_CANCELLED,
                    traceId,
                    null,
                    auditDetails
            ));

            UUID eventId = UUID.randomUUID();
            Map<String, Object> envelope = new LinkedHashMap<>();
            envelope.put("eventId", eventId.toString());
            envelope.put("eventType", "payment.cancelled");
            envelope.put("eventVersion", 1);
            envelope.put("occurredAt", now.toString());
            envelope.put("tenantId", tenantId.toString());
            envelope.put("locationId", saved.getVenueId().toString());
            envelope.put("traceId", traceId);
            envelope.put("actor", Map.of("type", "SYSTEM"));
            envelope.put("payload", Map.of(
                    "paymentId", saved.getId().toString(),
                    "sessionId", sessionId.toString(),
                    "venueId", saved.getVenueId().toString(),
                    "status", PaymentStatus.CANCELLED.name(),
                    "amountPaise", saved.getAmountPaise()
            ));

            outboxEventRepository.save(OutboxEvent.builder()
                    .tenantId(tenantId)
                    .locationId(saved.getVenueId())
                    .eventType("payment.cancelled")
                    .aggregateType("PAYMENT")
                    .aggregateId(saved.getId().toString())
                    .payload(serializeJson(envelope))
                    .status("PENDING")
                    .attempts(0)
                    .createdAt(utcNow)
                    .build());
        }
    }

    private static String serializeJson(Map<String, Object> envelope) {
        try {
            return JSON.writeValueAsString(envelope);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize payment outbox envelope", ex);
        }
    }

    private static void assertTenantContextMatches(UUID tenantId) {
        Optional<UUID> staffTenant = TenantContext.currentTenantId();
        if (staffTenant.isPresent() && !staffTenant.get().equals(tenantId)) {
            throw new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Resource not found");
        }
        Optional<CustomerSessionContext.CustomerSessionPrincipal> customerPrincipal = CustomerSessionContext.get();
        if (customerPrincipal.isPresent() && !tenantId.equals(customerPrincipal.get().tenantId())) {
            throw new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Resource not found");
        }
        if (staffTenant.isEmpty()
                && customerPrincipal.isEmpty()
                && ScopeContext.current().map(ScopeContext::isPlatformScoped).orElse(false)) {
            throw new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Resource not found");
        }
    }
}
