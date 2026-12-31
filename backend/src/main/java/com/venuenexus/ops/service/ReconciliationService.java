package com.venuenexus.ops.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.venuenexus.audit.model.AuditEvent;
import com.venuenexus.audit.model.AuditEventType;
import com.venuenexus.audit.service.AuditLogService;
import com.venuenexus.common.filter.TraceIdFilter;
import com.venuenexus.ops.api.ReconciliationRunResponse;
import com.venuenexus.ops.entity.ReconciliationRun;
import com.venuenexus.ops.entity.ReconciliationStatus;
import com.venuenexus.ops.repository.ReconciliationRunRepository;
import com.venuenexus.payment.entity.Payment;
import com.venuenexus.payment.entity.PaymentProviderType;
import com.venuenexus.payment.entity.PaymentStatus;
import com.venuenexus.payment.provider.PaymentProvider;
import com.venuenexus.payment.provider.PaymentProvider.ProviderException;
import com.venuenexus.payment.provider.PaymentProvider.ProviderPayment;
import com.venuenexus.payment.port.PaymentDataPort;
import com.venuenexus.platform.entity.OutboxEvent;
import com.venuenexus.platform.metrics.NexusMetrics;
import com.venuenexus.platform.repository.OutboxEventRepository;
import com.venuenexus.session.api.StaffActor;
import com.venuenexus.venue.entity.Location;
import com.venuenexus.venue.repository.LocationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Compares internal online payments against provider settlement records for a target date,
 * flagging mismatches as {@code needs_review} and emitting {@code payment.needs_review} events
 * without ever altering payment amounts or marking mismatched records paid.
 */
@Service
public class ReconciliationService {

    private static final Logger log = LoggerFactory.getLogger(ReconciliationService.class);
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final String AGGREGATE_TYPE = "RECONCILIATION";

    private final ReconciliationRunRepository reconciliationRunRepository;
    private final PaymentDataPort paymentRepository;
    private final LocationRepository locationRepository;
    private final PaymentProvider paymentProvider;
    private final AuditLogService auditLogService;
    private final OutboxEventRepository outboxEventRepository;
    private final NexusMetrics metrics;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public ReconciliationService(
            ReconciliationRunRepository reconciliationRunRepository,
            PaymentDataPort paymentRepository,
            LocationRepository locationRepository,
            PaymentProvider paymentProvider,
            AuditLogService auditLogService,
            OutboxEventRepository outboxEventRepository,
            NexusMetrics metrics,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this.reconciliationRunRepository = Objects.requireNonNull(reconciliationRunRepository);
        this.paymentRepository = Objects.requireNonNull(paymentRepository);
        this.locationRepository = Objects.requireNonNull(locationRepository);
        this.paymentProvider = Objects.requireNonNull(paymentProvider);
        this.auditLogService = Objects.requireNonNull(auditLogService);
        this.outboxEventRepository = Objects.requireNonNull(outboxEventRepository);
        this.metrics = Objects.requireNonNull(metrics);
        this.objectMapper = Objects.requireNonNull(objectMapper);
        this.clock = Objects.requireNonNull(clock);
    }

    @Transactional
    public ReconciliationRunResponse runForDate(UUID tenantId, LocalDate requestedDate, StaffActor actor) {
        LocalDate targetDate = requestedDate != null
                ? requestedDate
                : LocalDate.now(clock.withZone(IST)).minusDays(1);

        OffsetDateTime startOfDayUtc = targetDate.atStartOfDay(IST).toInstant().atOffset(ZoneOffset.UTC);
        OffsetDateTime endOfDayUtc = targetDate.plusDays(1).atStartOfDay(IST).toInstant().atOffset(ZoneOffset.UTC);
        OffsetDateTime now = OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC);

        ReconciliationRun run = reconciliationRunRepository.findByTenantIdAndRunDate(tenantId, targetDate)
                .orElseGet(() -> ReconciliationRun.builder()
                        .tenantId(tenantId)
                        .runDate(targetDate)
                        .status(ReconciliationStatus.RUNNING)
                        .startedAt(now)
                        .build());
        run.setStatus(ReconciliationStatus.RUNNING);
        run.setStartedAt(now);
        run = reconciliationRunRepository.save(run);

        List<ProviderPayment> providerPayments;
        try {
            providerPayments = paymentProvider.fetchPaymentsForDate(targetDate);
        } catch (ProviderException ex) {
            log.warn("Reconciliation provider fetch failed safely [tenantId={}, date={}]: {}",
                    tenantId, targetDate, ex.getClass().getSimpleName());
            run.setStatus(ReconciliationStatus.FAILED);
            run.setFinishedAt(OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC));
            run.setDetails(serializeJson(List.of(Map.of(
                    "type", "PROVIDER_UNAVAILABLE",
                    "reason", "Provider payment listing failed"
            ))));
            return toResponse(reconciliationRunRepository.save(run));
        }

        List<Payment> localPaid = paymentRepository.findByTenantIdAndStatusAndPaidAtBetweenOrderByPaidAtAsc(
                        tenantId, PaymentStatus.PAID, startOfDayUtc, endOfDayUtc)
                .stream()
                .filter(p -> p.getProvider() != PaymentProviderType.OFFLINE)
                .toList();

        Map<String, Payment> localByProviderPaymentId = new LinkedHashMap<>();
        Map<String, Payment> localByProviderOrderId = new LinkedHashMap<>();
        for (Payment p : localPaid) {
            if (p.getProviderPaymentId() != null && !p.getProviderPaymentId().isBlank()) {
                localByProviderPaymentId.put(p.getProviderPaymentId(), p);
            }
            if (p.getProviderOrderId() != null && !p.getProviderOrderId().isBlank()) {
                localByProviderOrderId.put(p.getProviderOrderId(), p);
            }
        }

        Map<String, List<ProviderPayment>> capturedByOrder = new LinkedHashMap<>();
        for (ProviderPayment pp : providerPayments) {
            if (pp.orderId() != null && "captured".equalsIgnoreCase(pp.status())) {
                capturedByOrder.computeIfAbsent(pp.orderId(), ignored -> new ArrayList<>()).add(pp);
            }
        }

        List<Map<String, Object>> mismatches = new ArrayList<>();
        UUID fallbackLocationId = resolveFallbackLocationId(tenantId);

        for (ProviderPayment pp : providerPayments) {
            if (!"captured".equalsIgnoreCase(pp.status())) {
                continue;
            }
            Payment matched = localByProviderPaymentId.get(pp.paymentId());
            if (matched == null && pp.orderId() != null) {
                matched = localByProviderOrderId.get(pp.orderId());
            }

            if (matched == null) {
                Optional<Payment> existingAnyState = pp.paymentId() != null
                        ? paymentRepository.findByProviderAndProviderPaymentId(
                                PaymentProviderType.RAZORPAY, pp.paymentId())
                        : java.util.Optional.empty();
                if (existingAnyState.isEmpty() && pp.paymentId() != null) {
                    existingAnyState = paymentRepository.findByProviderAndProviderPaymentId(
                            PaymentProviderType.FAKE, pp.paymentId());
                }
                if (existingAnyState.isEmpty() && pp.orderId() != null) {
                    existingAnyState = paymentRepository.findByTenantIdAndProviderOrderId(tenantId, pp.orderId());
                }

                if (existingAnyState.isPresent() && tenantId.equals(existingAnyState.get().getTenantId())) {
                    Payment local = existingAnyState.get();
                    flagPaymentForReview(local, "Captured at provider but local status is " + local.getStatus(), now);
                    mismatches.add(mismatchEntry("STATUS_MISMATCH", local.getId(), pp.paymentId(),
                            "Local payment in status " + local.getStatus()));
                } else {
                    mismatches.add(mismatchEntry("MISSING_LOCAL", null, pp.paymentId(),
                            "Captured provider payment has no local record"));
                    if (fallbackLocationId != null) {
                        emitNeedsReviewOutbox(tenantId, fallbackLocationId,
                                pp.paymentId() != null ? pp.paymentId() : targetDate.toString(),
                                now.toInstant(), "MISSING_LOCAL", null, pp.paymentId());
                    }
                }
                continue;
            }

            if (matched.getAmountPaise() != pp.amountPaise()) {
                flagPaymentForReview(matched, "Amount mismatch between local record and provider", now);
                mismatches.add(mismatchEntry("AMOUNT_MISMATCH", matched.getId(), pp.paymentId(),
                        "Local=" + matched.getAmountPaise() + ", provider=" + pp.amountPaise()));
            }
        }

        for (Map.Entry<String, List<ProviderPayment>> entry : capturedByOrder.entrySet()) {
            if (entry.getValue().size() > 1) {
                Payment local = localByProviderOrderId.get(entry.getKey());
                if (local != null) {
                    flagPaymentForReview(local, "Duplicate captures reported for provider order", now);
                }
                mismatches.add(mismatchEntry("DUPLICATE_CAPTURE",
                        local != null ? local.getId() : null,
                        entry.getValue().get(0).paymentId(),
                        "Multiple captured provider payments for order " + entry.getKey()));
            }
        }

        for (Payment local : localPaid) {
            boolean seenAtProvider = providerPayments.stream().anyMatch(pp ->
                    (local.getProviderPaymentId() != null && local.getProviderPaymentId().equals(pp.paymentId()))
                            || (local.getProviderOrderId() != null && local.getProviderOrderId().equals(pp.orderId())));
            if (!seenAtProvider) {
                flagPaymentForReview(local, "Local PAID payment missing from provider date report", now);
                mismatches.add(mismatchEntry("MISSING_AT_PROVIDER", local.getId(), local.getProviderPaymentId(),
                        "Local PAID payment absent from provider report"));
            }
        }

        int checkedCount = localPaid.size() + providerPayments.size();
        run.setCheckedCount(checkedCount);
        run.setMismatchCount(mismatches.size());
        run.setDetails(serializeJson(mismatches));
        run.setStatus(mismatches.isEmpty() ? ReconciliationStatus.OK : ReconciliationStatus.MISMATCH);
        run.setFinishedAt(OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC));
        ReconciliationRun saved = reconciliationRunRepository.save(run);

        metrics.recordReconciliationRun(mismatches.size());
        UUID actorId = actor != null ? actor.userId() : null;
        auditLogService.record(AuditEvent.success(
                tenantId,
                actorId,
                AuditEventType.RECOVERY_ACTION,
                currentTraceId(),
                null,
                Map.of(
                        "action", "RECONCILIATION_RUN",
                        "runDate", targetDate.toString(),
                        "checkedCount", checkedCount,
                        "mismatchCount", mismatches.size()
                )
        ));

        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public Page<ReconciliationRunResponse> listRuns(UUID tenantId, int page, int size) {
        return reconciliationRunRepository.findByTenantIdOrderByRunDateDesc(tenantId, PageRequest.of(page, size))
                .map(this::toResponse);
    }

    private void flagPaymentForReview(Payment payment, String note, OffsetDateTime now) {
        payment.setNeedsReview(true);
        payment.setReviewNote(note.length() > 200 ? note.substring(0, 200) : note);
        paymentRepository.save(payment);
        emitNeedsReviewOutbox(payment.getTenantId(), payment.getVenueId(),
                payment.getId().toString(), now.toInstant(), "RECONCILE_MISMATCH",
                payment.getId(), payment.getProviderPaymentId());
    }

    private void emitNeedsReviewOutbox(
            UUID tenantId,
            UUID locationId,
            String aggregateId,
            Instant occurredAt,
            String reason,
            UUID paymentId,
            String providerPaymentId
    ) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("reason", reason);
        if (paymentId != null) {
            payload.put("paymentId", paymentId.toString());
        }
        if (providerPaymentId != null) {
            payload.put("providerPaymentId", providerPaymentId);
        }

        UUID outboxId = UUID.randomUUID();
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("eventId", outboxId.toString());
        envelope.put("eventType", "payment.needs_review");
        envelope.put("eventVersion", 1);
        envelope.put("occurredAt", occurredAt.toString());
        envelope.put("tenantId", tenantId.toString());
        envelope.put("locationId", locationId.toString());
        envelope.put("traceId", currentTraceId());
        envelope.put("actor", Map.of("type", "SYSTEM"));
        envelope.put("payload", payload);

        outboxEventRepository.save(OutboxEvent.builder()
                .tenantId(tenantId)
                .locationId(locationId)
                .eventType("payment.needs_review")
                .aggregateType(AGGREGATE_TYPE)
                .aggregateId(aggregateId)
                .payload(serializeJson(envelope))
                .status("PENDING")
                .attempts(0)
                .createdAt(OffsetDateTime.ofInstant(occurredAt, ZoneOffset.UTC))
                .build());
    }

    private UUID resolveFallbackLocationId(UUID tenantId) {
        return locationRepository.searchLocations(tenantId, null, null, PageRequest.of(0, 1))
                .getContent()
                .stream()
                .map(Location::getId)
                .findFirst()
                .orElse(null);
    }

    private static Map<String, Object> mismatchEntry(
            String type,
            UUID paymentId,
            String providerPaymentId,
            String reason
    ) {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("type", type);
        if (paymentId != null) {
            entry.put("paymentId", paymentId.toString());
        }
        if (providerPaymentId != null) {
            entry.put("providerPaymentId", providerPaymentId);
        }
        entry.put("reason", reason);
        return entry;
    }

    private String serializeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize reconciliation details", ex);
        }
    }

    private static String currentTraceId() {
        String traceId = TraceIdFilter.getCurrentTraceId();
        return (traceId == null || traceId.isBlank()) ? UUID.randomUUID().toString() : traceId;
    }

    private ReconciliationRunResponse toResponse(ReconciliationRun run) {
        return new ReconciliationRunResponse(
                run.getId(),
                run.getTenantId(),
                run.getRunDate(),
                run.getStatus(),
                run.getCheckedCount(),
                run.getMismatchCount(),
                run.getDetails(),
                run.getStartedAt() != null ? run.getStartedAt().toInstant() : null,
                run.getFinishedAt() != null ? run.getFinishedAt().toInstant() : null
        );
    }
}
