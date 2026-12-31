package com.venuenexus.refund.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.venuenexus.audit.model.AuditEvent;
import com.venuenexus.audit.model.AuditEventType;
import com.venuenexus.audit.service.AuditLogService;
import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.common.filter.TraceIdFilter;
import com.venuenexus.config.NexusSprint3Properties;
import com.venuenexus.payment.entity.Payment;
import com.venuenexus.payment.entity.PaymentProviderType;
import com.venuenexus.payment.entity.PaymentStatus;
import com.venuenexus.payment.provider.PaymentProvider;
import com.venuenexus.payment.provider.PaymentProvider.ProviderException;
import com.venuenexus.payment.provider.PaymentProvider.ProviderRefund;
import com.venuenexus.payment.port.PaymentDataPort;
import com.venuenexus.platform.entity.OutboxEvent;
import com.venuenexus.platform.metrics.NexusMetrics;
import com.venuenexus.platform.repository.OutboxEventRepository;
import com.venuenexus.port.LocationSettingsQueryPort;
import com.venuenexus.port.ReceiptIssuancePort;
import com.venuenexus.port.ReceiptIssuancePort.ReceiptSummary;
import com.venuenexus.port.RefundWebhookPort;
import com.venuenexus.refund.api.CreateRefundRequest;
import com.venuenexus.refund.api.RefundDecisionRequest;
import com.venuenexus.refund.api.RefundResponse;
import com.venuenexus.refund.entity.Refund;
import com.venuenexus.refund.entity.RefundStatus;
import com.venuenexus.refund.repository.RefundRepository;
import com.venuenexus.session.api.StaffActor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Implements two-person refund request, manager approval/rejection, window and amount validation,
 * scheduled {@code RefundJob} execution fallback, provider polling, webhook completion,
 * and refund receipt generation.
 */
@Service
public class RefundService implements RefundWebhookPort {

    private static final Logger log = LoggerFactory.getLogger(RefundService.class);
    private static final String AGGREGATE_TYPE = "REFUND";

    private final RefundRepository refundRepository;
    private final PaymentDataPort paymentRepository;
    private final LocationSettingsQueryPort locationSettingsQueryPort;
    private final PaymentProvider paymentProvider;
    private final ReceiptIssuancePort receiptIssuancePort;
    private final AuditLogService auditLogService;
    private final OutboxEventRepository outboxEventRepository;
    private final NexusMetrics metrics;
    private final NexusSprint3Properties properties;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public RefundService(
            RefundRepository refundRepository,
            PaymentDataPort paymentRepository,
            LocationSettingsQueryPort locationSettingsQueryPort,
            PaymentProvider paymentProvider,
            ObjectProvider<ReceiptIssuancePort> receiptIssuancePortProvider,
            AuditLogService auditLogService,
            OutboxEventRepository outboxEventRepository,
            NexusMetrics metrics,
            NexusSprint3Properties properties,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this.refundRepository = Objects.requireNonNull(refundRepository);
        this.paymentRepository = Objects.requireNonNull(paymentRepository);
        this.locationSettingsQueryPort = Objects.requireNonNull(locationSettingsQueryPort);
        this.paymentProvider = Objects.requireNonNull(paymentProvider);
        this.receiptIssuancePort = receiptIssuancePortProvider != null ? receiptIssuancePortProvider.getIfAvailable() : null;
        this.auditLogService = Objects.requireNonNull(auditLogService);
        this.outboxEventRepository = Objects.requireNonNull(outboxEventRepository);
        this.metrics = Objects.requireNonNull(metrics);
        this.properties = Objects.requireNonNull(properties);
        this.objectMapper = Objects.requireNonNull(objectMapper);
        this.clock = Objects.requireNonNull(clock);
    }

    @Transactional
    public RefundResponse requestRefund(
            UUID tenantId,
            StaffActor actor,
            CreateRefundRequest request,
            String idempotencyKey
    ) {
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 64) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Idempotency-Key header is required (max 64 chars)");
        }
        if (actor == null || actor.userId() == null) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "Authenticated staff identity is required");
        }

        String trimmedKey = idempotencyKey.trim();
        Refund existing = refundRepository.findByTenantIdAndIdempotencyKey(tenantId, trimmedKey).orElse(null);
        if (existing != null) {
            if (actor != null && !canAccessVenue(actor, existing.getVenueId())) {
                throw new ApiException(ErrorCode.ACCESS_DENIED, "Staff member is not scoped to this venue");
            }
            return toResponse(existing, null);
        }

        Payment payment = paymentRepository.lockByTenantIdAndId(tenantId, request.paymentId())
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Payment not found"));
        if (!canAccessVenue(actor, payment.getVenueId())) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "Staff member is not scoped to this venue");
        }
        if (payment.getStatus() != PaymentStatus.PAID || payment.getProvider() == PaymentProviderType.OFFLINE) {
            throw new ApiException(ErrorCode.REFUND_NOT_ALLOWED,
                    "Only paid online payments are eligible for refunds");
        }

        OffsetDateTime now = OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC);
        int windowDays = locationSettingsQueryPort.getRefundWindowDays(tenantId, payment.getVenueId());
        OffsetDateTime paidAnchor = payment.getPaidAt() != null ? payment.getPaidAt() : payment.getCreatedAt();
        if (paidAnchor != null && now.isAfter(paidAnchor.plusDays(windowDays))) {
            throw new ApiException(ErrorCode.REFUND_WINDOW_EXPIRED, "Refund window has expired");
        }

        long reservedPaise = refundRepository.sumReservedRefundPaiseByTenantIdAndPaymentId(tenantId, payment.getId());
        long remainingPaise = Math.max(0L, payment.getAmountPaise() - reservedPaise);
        if (request.amountPaise() <= 0L || request.amountPaise() > remainingPaise) {
            throw new ApiException(ErrorCode.REFUND_EXCEEDS_PAID,
                    "Refund amount exceeds the remaining refundable amount");
        }

        Refund saved = refundRepository.save(Refund.builder()
                .tenantId(tenantId)
                .venueId(payment.getVenueId())
                .paymentId(payment.getId())
                .amountPaise(request.amountPaise())
                .reason(request.reason().trim())
                .status(RefundStatus.REQUESTED)
                .requestedBy(actor.userId())
                .idempotencyKey(trimmedKey)
                .requestedAt(now)
                .build());

        metrics.recordRefundRequested();
        recordAudit(tenantId, actor.userId(), AuditEventType.REFUND_REQUESTED, Map.of(
                "refundId", saved.getId().toString(),
                "paymentId", payment.getId().toString(),
                "amountPaise", saved.getAmountPaise()
        ));
        emitOutbox(tenantId, saved.getVenueId(), saved.getId(), "refund.requested",
                actor.userId(), now.toInstant(), Map.of(
                        "refundId", saved.getId().toString(),
                        "paymentId", payment.getId().toString(),
                        "amountPaise", saved.getAmountPaise()
                ));

        return toResponse(saved, null);
    }

    @Transactional(readOnly = true)
    public Page<RefundResponse> listRefunds(
            UUID tenantId,
            StaffActor actor,
            UUID venueId,
            RefundStatus status,
            int page,
            int size
    ) {
        Pageable pageable = PageRequest.of(page, size);
        UUID scopedVenue = venueId;
        if (scopedVenue == null && actor != null && actor.venueIds() != null && actor.venueIds().size() == 1) {
            scopedVenue = actor.venueIds().iterator().next();
        }
        if (scopedVenue != null && actor != null && !canAccessVenue(actor, scopedVenue)) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "Staff member is not scoped to this venue");
        }

        Page<Refund> results;
        if (scopedVenue != null && status != null) {
            results = refundRepository.findByTenantIdAndVenueIdAndStatusOrderByRequestedAtAsc(
                    tenantId, scopedVenue, status, pageable);
        } else if (scopedVenue != null) {
            results = refundRepository.findByTenantIdAndVenueIdOrderByRequestedAtDesc(tenantId, scopedVenue, pageable);
        } else {
            results = refundRepository.findByTenantIdOrderByRequestedAtDesc(tenantId, pageable);
        }
        return results.map(r -> toResponse(r, null));
    }

    @Transactional(readOnly = true)
    public RefundResponse getRefund(UUID tenantId, UUID refundId, StaffActor actor) {
        Refund refund = refundRepository.findByTenantIdAndId(tenantId, refundId)
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Refund not found"));
        if (actor != null && !canAccessVenue(actor, refund.getVenueId())) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "Staff member is not scoped to this venue");
        }
        return toResponse(refund, null);
    }

    @Transactional
    public RefundResponse approveRefund(
            UUID tenantId,
            UUID refundId,
            StaffActor actor,
            RefundDecisionRequest decision
    ) {
        if (actor == null || actor.userId() == null) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "Authenticated staff identity is required");
        }
        Refund refund = refundRepository.lockByTenantIdAndId(tenantId, refundId)
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Refund not found"));
        if (!canAccessVenue(actor, refund.getVenueId())) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "Staff member is not scoped to this venue");
        }
        if (Objects.equals(refund.getRequestedBy(), actor.userId())) {
            throw new ApiException(ErrorCode.REFUND_NOT_ALLOWED,
                    "Requester cannot approve their own refund request");
        }
        if (refund.getStatus() != RefundStatus.REQUESTED) {
            throw new ApiException(ErrorCode.REFUND_NOT_ALLOWED,
                    "Refund cannot be approved in status " + refund.getStatus());
        }

        OffsetDateTime now = OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC);
        refund.setStatus(RefundStatus.APPROVED);
        refund.setDecidedBy(actor.userId());
        refund.setDecidedAt(now);
        if (decision != null && decision.note() != null && !decision.note().isBlank()) {
            refund.setDecisionNote(decision.note().trim());
        }
        Refund saved = refundRepository.save(refund);
        refundRepository.flush();

        metrics.recordRefundApproved();
        recordAudit(tenantId, actor.userId(), AuditEventType.REFUND_APPROVED, Map.of(
                "refundId", saved.getId().toString(),
                "paymentId", saved.getPaymentId().toString(),
                "amountPaise", saved.getAmountPaise()
        ));
        emitOutbox(tenantId, saved.getVenueId(), saved.getId(), "refund.approved",
                actor.userId(), now.toInstant(), Map.of(
                        "refundId", saved.getId().toString(),
                        "paymentId", saved.getPaymentId().toString(),
                        "amountPaise", saved.getAmountPaise()
                ));

        return toResponse(saved, null);
    }

    @Transactional
    public RefundResponse rejectRefund(
            UUID tenantId,
            UUID refundId,
            StaffActor actor,
            RefundDecisionRequest decision
    ) {
        if (actor == null || actor.userId() == null) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "Authenticated staff identity is required");
        }
        Refund refund = refundRepository.lockByTenantIdAndId(tenantId, refundId)
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Refund not found"));
        if (!canAccessVenue(actor, refund.getVenueId())) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "Staff member is not scoped to this venue");
        }
        if (Objects.equals(refund.getRequestedBy(), actor.userId())) {
            throw new ApiException(ErrorCode.REFUND_NOT_ALLOWED,
                    "Requester cannot decide their own refund request");
        }
        if (refund.getStatus() != RefundStatus.REQUESTED) {
            throw new ApiException(ErrorCode.REFUND_NOT_ALLOWED,
                    "Refund cannot be rejected in status " + refund.getStatus());
        }

        OffsetDateTime now = OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC);
        refund.setStatus(RefundStatus.REJECTED);
        refund.setDecidedBy(actor.userId());
        refund.setDecidedAt(now);
        refund.setDecisionNote(decision != null && decision.note() != null && !decision.note().isBlank()
                ? decision.note().trim()
                : "rejected");
        Refund saved = refundRepository.save(refund);

        metrics.recordRefundRejected();
        recordAudit(tenantId, actor.userId(), AuditEventType.REFUND_REJECTED, Map.of(
                "refundId", saved.getId().toString(),
                "reason", saved.getDecisionNote()
        ));
        emitOutbox(tenantId, saved.getVenueId(), saved.getId(), "refund.rejected",
                actor.userId(), now.toInstant(), Map.of(
                        "refundId", saved.getId().toString(),
                        "reason", saved.getDecisionNote()
                ));

        return toResponse(saved, null);
    }

    /**
     * Executes scheduled fallback processing: times out unapproved requests after
     * {@code nexus.refund.approval-timeout-hours}, dispatches {@code APPROVED} refunds to provider,
     * and polls {@code PROCESSING} refunds.
     */
    @Transactional
    public int processPendingRefunds() {
        OffsetDateTime now = OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC);
        OffsetDateTime approvalCutoff = now.minusHours(Math.max(1, properties.getRefund().getApprovalTimeoutHours()));
        int processed = 0;

        for (Refund expired : refundRepository.findByStatusAndRequestedAtBefore(RefundStatus.REQUESTED, approvalCutoff)) {
            Refund locked = refundRepository.lockByTenantIdAndId(expired.getTenantId(), expired.getId()).orElse(null);
            if (locked != null && locked.getStatus() == RefundStatus.REQUESTED) {
                locked.setStatus(RefundStatus.REJECTED);
                locked.setDecidedAt(now);
                locked.setDecisionNote("no decision");
                refundRepository.save(locked);
                metrics.recordRefundRejected();
                recordAudit(locked.getTenantId(), null, AuditEventType.REFUND_REJECTED, Map.of(
                        "refundId", locked.getId().toString(),
                        "reason", "no decision"
                ));
                emitOutbox(locked.getTenantId(), locked.getVenueId(), locked.getId(), "refund.rejected",
                        null, now.toInstant(), Map.of(
                                "refundId", locked.getId().toString(),
                                "reason", "no decision"
                        ));
                processed++;
            }
        }

        for (Refund approved : refundRepository.findByStatusOrderByRequestedAtAsc(RefundStatus.APPROVED)) {
            processApprovedRefund(approved.getTenantId(), approved.getId());
            processed++;
        }

        for (Refund pending : refundRepository.findByStatusOrderByRequestedAtAsc(RefundStatus.PROCESSING)) {
            pollProcessingRefund(pending.getTenantId(), pending.getId());
            processed++;
        }

        return processed;
    }

    @Transactional
    public RefundResponse processApprovedRefund(UUID tenantId, UUID refundId) {
        Refund refund = refundRepository.lockByTenantIdAndId(tenantId, refundId)
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Refund not found"));
        if (refund.getStatus() == RefundStatus.COMPLETED) {
            return toResponse(refund, null);
        }
        if (refund.getStatus() != RefundStatus.APPROVED) {
            return toResponse(refund, null);
        }

        Payment payment = paymentRepository.lockByTenantIdAndId(tenantId, refund.getPaymentId())
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Payment not found"));
        if (payment.getProviderPaymentId() == null || payment.getProviderPaymentId().isBlank()) {
            return markRefundFailed(refund, "Missing provider payment reference");
        }

        ProviderRefund providerRefund;
        try {
            providerRefund = paymentProvider.refund(
                    payment.getProviderPaymentId(),
                    refund.getAmountPaise(),
                    refund.getIdempotencyKey()
            );
        } catch (ProviderException ex) {
            if (ex.isRetryable()) {
                log.warn("Retryable provider failure while executing refund [refundId={}]: {}",
                        refundId, ex.getClass().getSimpleName());
                return toResponse(refund, null);
            }
            return markRefundFailed(refund, "Provider rejected refund");
        }

        refund.setProviderRefundId(providerRefund.refundId());
        String status = providerRefund.status() != null ? providerRefund.status().trim().toLowerCase() : "pending";
        if ("processed".equals(status)) {
            return completeRefundInternal(refund, payment);
        }
        if ("failed".equals(status)) {
            return markRefundFailed(refund, "Provider refund failed");
        }
        refund.setStatus(RefundStatus.PROCESSING);
        return toResponse(refundRepository.save(refund), null);
    }

    @Transactional
    public void pollProcessingRefund(UUID tenantId, UUID refundId) {
        Refund refund = refundRepository.lockByTenantIdAndId(tenantId, refundId).orElse(null);
        if (refund == null || refund.getStatus() != RefundStatus.PROCESSING
                || refund.getProviderRefundId() == null) {
            return;
        }
        ProviderRefund fetched;
        try {
            fetched = paymentProvider.fetchRefund(refund.getProviderRefundId());
        } catch (ProviderException ex) {
            log.warn("Refund status poll skipped safely [refundId={}]: {}", refundId, ex.getClass().getSimpleName());
            return;
        }
        String status = fetched != null && fetched.status() != null ? fetched.status().trim().toLowerCase() : "";
        if ("processed".equals(status)) {
            Payment payment = paymentRepository.lockByTenantIdAndId(tenantId, refund.getPaymentId()).orElse(null);
            if (payment != null) {
                completeRefundInternal(refund, payment);
            }
        } else if ("failed".equals(status)) {
            markRefundFailed(refund, "Provider refund failed");
        }
    }

    @Override
    @Transactional
    public void handleRefundProcessed(UUID tenantId, String providerRefundId, String providerPaymentId) {
        if (providerRefundId == null || providerRefundId.isBlank()) {
            return;
        }
        Refund refund = refundRepository.findByTenantIdAndProviderRefundId(tenantId, providerRefundId).orElse(null);
        if (refund == null) {
            return;
        }
        Refund locked = refundRepository.lockByTenantIdAndId(tenantId, refund.getId()).orElse(null);
        if (locked == null || locked.getStatus() == RefundStatus.COMPLETED
                || locked.getStatus() == RefundStatus.FAILED
                || locked.getStatus() == RefundStatus.REJECTED) {
            return;
        }
        Payment payment = paymentRepository.lockByTenantIdAndId(tenantId, locked.getPaymentId()).orElse(null);
        if (payment != null) {
            completeRefundInternal(locked, payment);
        }
    }

    @Override
    @Transactional
    public void handleRefundFailed(
            UUID tenantId,
            String providerRefundId,
            String providerPaymentId,
            String failureReason
    ) {
        if (providerRefundId == null || providerRefundId.isBlank()) {
            return;
        }
        Refund refund = refundRepository.findByTenantIdAndProviderRefundId(tenantId, providerRefundId).orElse(null);
        if (refund == null) {
            return;
        }
        Refund locked = refundRepository.lockByTenantIdAndId(tenantId, refund.getId()).orElse(null);
        if (locked != null && locked.getStatus() != RefundStatus.COMPLETED
                && locked.getStatus() != RefundStatus.FAILED) {
            markRefundFailed(locked, failureReason != null ? failureReason : "Provider refund failed");
        }
    }

    private RefundResponse completeRefundInternal(Refund refund, Payment payment) {
        if (refund.getStatus() == RefundStatus.COMPLETED) {
            return toResponse(refund, null);
        }
        OffsetDateTime now = OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC);
        refund.setStatus(RefundStatus.COMPLETED);
        refund.setCompletedAt(now);
        Refund savedRefund = refundRepository.save(refund);

        long updatedRefunded = Math.min(payment.getAmountPaise(),
                (payment.getRefundedPaise() != null ? payment.getRefundedPaise() : 0L) + savedRefund.getAmountPaise());
        payment.setRefundedPaise(updatedRefunded);
        paymentRepository.save(payment);
        paymentRepository.flush();

        UUID receiptId = null;
        if (receiptIssuancePort != null) {
            ReceiptSummary summary = receiptIssuancePort.issueRefundReceipt(
                    savedRefund.getTenantId(),
                    savedRefund.getVenueId(),
                    payment.getSessionId(),
                    savedRefund.getId()
            );
            receiptId = summary != null ? summary.receiptId() : null;
        }

        metrics.recordRefund();
        recordAudit(savedRefund.getTenantId(), savedRefund.getDecidedBy(), AuditEventType.REFUND_COMPLETED, Map.of(
                "refundId", savedRefund.getId().toString(),
                "paymentId", payment.getId().toString(),
                "amountPaise", savedRefund.getAmountPaise()
        ));
        emitOutbox(savedRefund.getTenantId(), savedRefund.getVenueId(), savedRefund.getId(), "refund.completed",
                savedRefund.getDecidedBy(), now.toInstant(), Map.of(
                        "refundId", savedRefund.getId().toString(),
                        "paymentId", payment.getId().toString(),
                        "amountPaise", savedRefund.getAmountPaise()
                ));

        return toResponse(savedRefund, receiptId);
    }

    private RefundResponse markRefundFailed(Refund refund, String reason) {
        OffsetDateTime now = OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC);
        refund.setStatus(RefundStatus.FAILED);
        if (refund.getDecisionNote() == null || refund.getDecisionNote().isBlank()) {
            refund.setDecisionNote(reason);
        }
        Refund saved = refundRepository.save(refund);
        metrics.recordRefundFailed();
        recordAudit(saved.getTenantId(), saved.getDecidedBy(), AuditEventType.REFUND_FAILED, Map.of(
                "refundId", saved.getId().toString(),
                "reason", reason
        ));
        emitOutbox(saved.getTenantId(), saved.getVenueId(), saved.getId(), "refund.failed",
                saved.getDecidedBy(), now.toInstant(), Map.of(
                        "refundId", saved.getId().toString(),
                        "reason", reason
                ));
        return toResponse(saved, null);
    }

    private void recordAudit(UUID tenantId, UUID actorId, AuditEventType eventType, Map<String, Object> details) {
        auditLogService.record(AuditEvent.success(
                tenantId,
                actorId,
                eventType,
                currentTraceId(),
                null,
                details
        ));
    }

    private void emitOutbox(
            UUID tenantId,
            UUID locationId,
            UUID aggregateId,
            String eventType,
            UUID actorId,
            Instant occurredAt,
            Map<String, Object> payload
    ) {
        UUID outboxId = UUID.randomUUID();
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("eventId", outboxId.toString());
        envelope.put("eventType", eventType);
        envelope.put("eventVersion", 1);
        envelope.put("occurredAt", occurredAt.toString());
        envelope.put("tenantId", tenantId.toString());
        envelope.put("locationId", locationId.toString());
        envelope.put("traceId", currentTraceId());
        envelope.put("actor", actorId != null
                ? Map.of("type", "STAFF", "id", actorId.toString())
                : Map.of("type", "SYSTEM"));
        envelope.put("payload", payload);

        outboxEventRepository.save(OutboxEvent.builder()
                .tenantId(tenantId)
                .locationId(locationId)
                .eventType(eventType)
                .aggregateType(AGGREGATE_TYPE)
                .aggregateId(aggregateId.toString())
                .payload(serializeJson(envelope))
                .status("PENDING")
                .attempts(0)
                .createdAt(OffsetDateTime.ofInstant(occurredAt, ZoneOffset.UTC))
                .build());
    }

    private String serializeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize refund outbox payload", ex);
        }
    }

    private static String currentTraceId() {
        String traceId = TraceIdFilter.getCurrentTraceId();
        return (traceId == null || traceId.isBlank()) ? UUID.randomUUID().toString() : traceId;
    }

    private static boolean canAccessVenue(StaffActor actor, UUID venueId) {
        if (actor.roles().contains("TENANT_ADMIN") && actor.venueIds().isEmpty()) {
            return true;
        }
        return actor.venueIds().contains(venueId);
    }

    private RefundResponse toResponse(Refund refund, UUID receiptId) {
        return new RefundResponse(
                refund.getId(),
                refund.getTenantId(),
                refund.getVenueId(),
                refund.getPaymentId(),
                refund.getAmountPaise(),
                refund.getReason(),
                refund.getStatus(),
                refund.getRequestedBy(),
                refund.getDecidedBy(),
                refund.getDecisionNote(),
                refund.getProviderRefundId(),
                refund.getRequestedAt() != null ? refund.getRequestedAt().toInstant() : null,
                refund.getDecidedAt() != null ? refund.getDecidedAt().toInstant() : null,
                refund.getCompletedAt() != null ? refund.getCompletedAt().toInstant() : null,
                receiptId
        );
    }
}
