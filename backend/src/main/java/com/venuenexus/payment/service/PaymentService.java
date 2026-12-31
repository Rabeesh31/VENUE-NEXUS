package com.venuenexus.payment.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.venuenexus.audit.model.AuditEvent;
import com.venuenexus.audit.model.AuditEventType;
import com.venuenexus.audit.service.AuditLogService;
import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.common.filter.TraceIdFilter;
import com.venuenexus.config.NexusSprint3Properties;
import com.venuenexus.payment.api.BillResponse;
import com.venuenexus.payment.api.ConfirmPaymentRequest;
import com.venuenexus.payment.api.OfflineSettleRequest;
import com.venuenexus.payment.api.PaymentResponse;
import com.venuenexus.payment.api.StaffPaymentResponse;
import com.venuenexus.payment.entity.Payment;
import com.venuenexus.payment.entity.PaymentMethod;
import com.venuenexus.payment.entity.PaymentOrderLink;
import com.venuenexus.payment.entity.PaymentOrderLinkId;
import com.venuenexus.payment.entity.PaymentProviderType;
import com.venuenexus.payment.entity.PaymentStatus;
import com.venuenexus.payment.provider.PaymentProvider;
import com.venuenexus.payment.provider.PaymentProvider.ProviderException;
import com.venuenexus.payment.provider.PaymentProvider.ProviderOrder;
import com.venuenexus.payment.provider.PaymentProvider.ProviderPayment;
import com.venuenexus.payment.repository.PaymentOrderLinkRepository;
import com.venuenexus.payment.repository.PaymentRepository;
import com.venuenexus.platform.entity.OutboxEvent;
import com.venuenexus.platform.metrics.NexusMetrics;
import com.venuenexus.platform.repository.OutboxEventRepository;
import com.venuenexus.port.LocationSettingsQueryPort;
import com.venuenexus.port.OrderBillingQueryPort;
import com.venuenexus.port.OrderBillingQueryPort.BillableOrder;
import com.venuenexus.port.OrderCompletionPort;
import com.venuenexus.port.ReceiptIssuancePort;
import com.venuenexus.port.ReceiptIssuancePort.ReceiptSummary;
import com.venuenexus.session.api.SessionView;
import com.venuenexus.session.api.StaffActor;
import com.venuenexus.session.entity.CustomerSession;
import com.venuenexus.session.entity.SessionEndReason;
import com.venuenexus.session.entity.SessionState;
import com.venuenexus.session.repository.CustomerSessionRepository;
import com.venuenexus.session.service.OrderViewTokenService;
import com.venuenexus.session.service.TransactionCompleteHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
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
 * Orchestrates customer online checkout, offline staff settlement, payment verification,
 * Redis in-flight locking, oldest-first order allocation, timeouts, and payment-triggered session logout.
 */
@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);
    private static final String AGGREGATE_TYPE = "PAYMENT";
    private static final List<PaymentStatus> OPEN_STATUSES =
            List.of(PaymentStatus.CREATED, PaymentStatus.PROCESSING);

    private final PaymentRepository paymentRepository;
    private final PaymentOrderLinkRepository paymentOrderLinkRepository;
    private final CustomerSessionRepository customerSessionRepository;
    private final OrderBillingQueryPort orderBillingQueryPort;
    private final LocationSettingsQueryPort locationSettingsQueryPort;
    private final PaymentProvider paymentProvider;
    private final TransactionCompleteHandler transactionCompleteHandler;
    private final OrderViewTokenService orderViewTokenService;
    private final ReceiptIssuancePort receiptIssuancePort;
    private final OrderCompletionPort orderCompletionPort;
    private final AuditLogService auditLogService;
    private final OutboxEventRepository outboxEventRepository;
    private final NexusMetrics metrics;
    private final StringRedisTemplate redisTemplate;
    private final NexusSprint3Properties properties;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public PaymentService(
            PaymentRepository paymentRepository,
            PaymentOrderLinkRepository paymentOrderLinkRepository,
            CustomerSessionRepository customerSessionRepository,
            OrderBillingQueryPort orderBillingQueryPort,
            LocationSettingsQueryPort locationSettingsQueryPort,
            PaymentProvider paymentProvider,
            TransactionCompleteHandler transactionCompleteHandler,
            OrderViewTokenService orderViewTokenService,
            ObjectProvider<ReceiptIssuancePort> receiptIssuancePortProvider,
            ObjectProvider<OrderCompletionPort> orderCompletionPortProvider,
            AuditLogService auditLogService,
            OutboxEventRepository outboxEventRepository,
            NexusMetrics metrics,
            ObjectProvider<StringRedisTemplate> redisTemplateProvider,
            NexusSprint3Properties properties,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this.paymentRepository = Objects.requireNonNull(paymentRepository);
        this.paymentOrderLinkRepository = Objects.requireNonNull(paymentOrderLinkRepository);
        this.customerSessionRepository = Objects.requireNonNull(customerSessionRepository);
        this.orderBillingQueryPort = Objects.requireNonNull(orderBillingQueryPort);
        this.locationSettingsQueryPort = Objects.requireNonNull(locationSettingsQueryPort);
        this.paymentProvider = Objects.requireNonNull(paymentProvider);
        this.transactionCompleteHandler = Objects.requireNonNull(transactionCompleteHandler);
        this.orderViewTokenService = Objects.requireNonNull(orderViewTokenService);
        this.receiptIssuancePort = receiptIssuancePortProvider != null ? receiptIssuancePortProvider.getIfAvailable() : null;
        this.orderCompletionPort = orderCompletionPortProvider != null ? orderCompletionPortProvider.getIfAvailable() : null;
        this.auditLogService = Objects.requireNonNull(auditLogService);
        this.outboxEventRepository = Objects.requireNonNull(outboxEventRepository);
        this.metrics = Objects.requireNonNull(metrics);
        this.redisTemplate = redisTemplateProvider != null ? redisTemplateProvider.getIfAvailable() : null;
        this.properties = Objects.requireNonNull(properties);
        this.objectMapper = Objects.requireNonNull(objectMapper);
        this.clock = Objects.requireNonNull(clock);
    }

    @Transactional(readOnly = true)
    public BillResponse getBill(UUID tenantId, UUID venueId, UUID sessionId) {
        List<BillableOrder> billableOrders = orderBillingQueryPort.findBillableOrders(tenantId, venueId, sessionId);
        long totalPaise = billableOrders.stream().mapToLong(BillableOrder::totalPaise).sum();
        long paidPaise = paymentRepository.sumPaidPaiseByTenantIdAndSessionId(tenantId, sessionId);
        long outstandingPaise = billableOrders.stream().mapToLong(BillableOrder::unpaidPaise).sum();

        List<BillResponse.BillOrderLine> lines = billableOrders.stream()
                .map(o -> new BillResponse.BillOrderLine(
                        o.orderId(),
                        o.orderNumber(),
                        o.totalPaise(),
                        o.alreadyPaidPaise(),
                        o.unpaidPaise(),
                        o.createdAt()))
                .toList();

        Payment open = paymentRepository.findByTenantIdAndSessionIdAndStatusIn(tenantId, sessionId, OPEN_STATUSES)
                .orElse(null);

        return new BillResponse(
                sessionId,
                properties.getPayment().getCurrency(),
                totalPaise,
                paidPaise,
                outstandingPaise,
                lines,
                open != null ? toPaymentResponse(open, null, null) : null
        );
    }

    @Transactional
    public PaymentResponse createPayment(UUID tenantId, UUID venueId, UUID sessionId, String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 64) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Idempotency-Key header is required (max 64 chars)");
        }
        CustomerSession session = lockActiveSession(tenantId, venueId, sessionId);

        Optional<Payment> existingByKey = paymentRepository.findByTenantIdAndSessionIdAndIdempotencyKey(
                tenantId, sessionId, idempotencyKey.trim());
        if (existingByKey.isPresent()) {
            Payment p = existingByKey.get();
            return toPaymentResponse(p, null, resolveOrderViewTokenIfEnded(session));
        }

        Optional<Payment> existingOpen = paymentRepository.findByTenantIdAndSessionIdAndStatusIn(
                tenantId, sessionId, OPEN_STATUSES);
        if (existingOpen.isPresent()) {
            if (existingOpen.get().getStatus() == PaymentStatus.PROCESSING) {
                throw new ApiException(ErrorCode.PAYMENT_IN_FLIGHT,
                        "Another payment is currently processing for this session");
            }
            throw new ApiException(ErrorCode.CONFLICT_DUPLICATE,
                    "An open payment already exists for this session");
        }

        List<BillableOrder> billableOrders = orderBillingQueryPort.findBillableOrders(tenantId, venueId, sessionId);
        long outstandingPaise = billableOrders.stream().mapToLong(BillableOrder::unpaidPaise).sum();
        if (outstandingPaise <= 0L) {
            throw new ApiException(ErrorCode.ORDER_NOT_PAYABLE, "There is no outstanding amount to pay");
        }

        List<BillAllocator.UnpaidOrder> unpaidOrders = billableOrders.stream()
                .filter(o -> o.unpaidPaise() > 0L)
                .map(o -> new BillAllocator.UnpaidOrder(o.orderId(), o.unpaidPaise()))
                .toList();
        List<BillAllocator.Allocation> allocations = BillAllocator.allocate(outstandingPaise, unpaidOrders);

        String receiptRef = "sess_" + sessionId.toString().replace("-", "").substring(0, 12);
        ProviderOrder providerOrder;
        try {
            providerOrder = paymentProvider.createOrder(outstandingPaise, receiptRef);
        } catch (ProviderException ex) {
            throw new ApiException(ErrorCode.PAYMENT_PROVIDER_ERROR, "Unable to initiate payment with provider");
        }

        OffsetDateTime now = OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC);
        Payment saved = paymentRepository.save(Payment.builder()
                .tenantId(tenantId)
                .venueId(venueId)
                .sessionId(sessionId)
                .provider(currentProviderType())
                .providerOrderId(providerOrder.orderId())
                .amountPaise(outstandingPaise)
                .currency(properties.getPayment().getCurrency())
                .status(PaymentStatus.CREATED)
                .refundedPaise(0L)
                .idempotencyKey(idempotencyKey.trim())
                .statusChangedAt(now)
                .build());

        for (BillAllocator.Allocation allocation : allocations) {
            paymentOrderLinkRepository.save(PaymentOrderLink.builder()
                    .id(new PaymentOrderLinkId(saved.getId(), allocation.orderId()))
                    .tenantId(tenantId)
                    .payment(saved)
                    .amountPaise(allocation.amountPaise())
                    .build());
        }

        metrics.recordPaymentCreated();
        recordAudit(tenantId, null, AuditEventType.PAYMENT_CREATED, Map.of(
                "paymentId", saved.getId().toString(),
                "sessionId", sessionId.toString(),
                "amountPaise", saved.getAmountPaise(),
                "provider", saved.getProvider().name()
        ));
        emitOutbox(tenantId, venueId, saved.getId(), "payment.created", null, now.toInstant(), Map.of(
                "paymentId", saved.getId().toString(),
                "sessionId", sessionId.toString(),
                "amountPaise", saved.getAmountPaise(),
                "status", saved.getStatus().name()
        ));

        return toPaymentResponse(saved, null, null);
    }

    @Transactional
    public PaymentResponse checkoutStarted(UUID tenantId, UUID venueId, UUID sessionId, UUID paymentId) {
        lockSession(tenantId, venueId, sessionId);
        Payment payment = lockOwnedPayment(tenantId, venueId, sessionId, paymentId);

        if (payment.getStatus() == PaymentStatus.PROCESSING) {
            return toPaymentResponse(payment, null, null);
        }
        if (!PaymentTransitions.isAllowed(payment.getStatus(), PaymentStatus.PROCESSING)) {
            throw new ApiException(ErrorCode.INVALID_ORDER_TRANSITION,
                    "Payment cannot start checkout in status " + payment.getStatus());
        }

        acquireInFlightLock(sessionId, payment.getId());

        OffsetDateTime now = OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC);
        payment.setStatus(PaymentStatus.PROCESSING);
        payment.setCheckoutStartedAt(now);
        payment.setStatusChangedAt(now);
        Payment saved = paymentRepository.save(payment);
        paymentRepository.flush();
        return toPaymentResponse(saved, null, null);
    }

    @Transactional
    public PaymentResponse cancelPayment(UUID tenantId, UUID venueId, UUID sessionId, UUID paymentId) {
        lockSession(tenantId, venueId, sessionId);
        Payment payment = lockOwnedPayment(tenantId, venueId, sessionId, paymentId);

        if (payment.getStatus() == PaymentStatus.CANCELLED) {
            return toPaymentResponse(payment, null, null);
        }
        if (!PaymentTransitions.isAllowed(payment.getStatus(), PaymentStatus.CANCELLED)) {
            throw new ApiException(ErrorCode.INVALID_ORDER_TRANSITION,
                    "Payment cannot be cancelled in status " + payment.getStatus());
        }

        if (payment.getStatus() == PaymentStatus.PROCESSING
                && payment.getProviderPaymentId() != null
                && !payment.getProviderPaymentId().isBlank()) {
            try {
                ProviderPayment providerPayment = paymentProvider.fetchPayment(payment.getProviderPaymentId());
                if (providerPayment != null && "captured".equalsIgnoreCase(providerPayment.status())) {
                    throw new ApiException(ErrorCode.INVALID_ORDER_TRANSITION,
                            "Payment has already been captured and cannot be cancelled");
                }
            } catch (ProviderException ex) {
                log.warn("Provider check during cancel failed safely [paymentId={}]: {}",
                        paymentId, ex.getClass().getSimpleName());
            }
        }

        OffsetDateTime now = OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC);
        payment.setStatus(PaymentStatus.CANCELLED);
        payment.setStatusChangedAt(now);
        Payment saved = paymentRepository.save(payment);
        paymentRepository.flush();
        releaseInFlightLock(sessionId);

        metrics.recordPaymentOutcome("cancelled");
        recordAudit(tenantId, null, AuditEventType.PAYMENT_CANCELLED, Map.of(
                "paymentId", saved.getId().toString(),
                "sessionId", sessionId.toString()
        ));
        emitOutbox(tenantId, venueId, saved.getId(), "payment.cancelled", null, now.toInstant(), Map.of(
                "paymentId", saved.getId().toString(),
                "sessionId", sessionId.toString(),
                "status", PaymentStatus.CANCELLED.name()
        ));

        return toPaymentResponse(saved, null, null);
    }

    @Transactional
    public PaymentResponse confirmPayment(
            UUID tenantId,
            UUID venueId,
            UUID sessionId,
            UUID paymentId,
            ConfirmPaymentRequest request
    ) {
        CustomerSession session = lockSession(tenantId, venueId, sessionId);
        Payment payment = lockOwnedPayment(tenantId, venueId, sessionId, paymentId);

        if (payment.getStatus() == PaymentStatus.PAID) {
            ReceiptSummary summary = issuePaymentReceiptSafely(payment);
            return toPaymentResponse(payment, summary != null ? summary.receiptId() : null,
                    resolveOrderViewTokenIfEnded(session));
        }

        if (payment.getStatus() == PaymentStatus.FAILED || payment.getStatus() == PaymentStatus.CANCELLED) {
            throw new ApiException(ErrorCode.INVALID_ORDER_TRANSITION,
                    "Payment is already in terminal state " + payment.getStatus());
        }

        if (request.razorpayOrderId() != null && !request.razorpayOrderId().isBlank()
                && !request.razorpayOrderId().equals(payment.getProviderOrderId())) {
            throw new ApiException(ErrorCode.PAYMENT_FAILED, "Payment order mismatch");
        }

        boolean validSignature = paymentProvider.verifyCheckoutSignature(
                payment.getProviderOrderId(),
                request.razorpayPaymentId(),
                request.razorpaySignature()
        );
        if (!validSignature) {
            throw new ApiException(ErrorCode.PAYMENT_FAILED, "Payment verification failed");
        }

        ProviderPayment providerPayment;
        try {
            providerPayment = paymentProvider.fetchPayment(request.razorpayPaymentId());
        } catch (ProviderException ex) {
            throw new ApiException(ErrorCode.PAYMENT_PROVIDER_ERROR, "Unable to verify payment with provider");
        }

        if (providerPayment == null
                || !Objects.equals(payment.getProviderOrderId(), providerPayment.orderId())
                || providerPayment.amountPaise() != payment.getAmountPaise()
                || !payment.getCurrency().equalsIgnoreCase(providerPayment.currency())) {
            throw new ApiException(ErrorCode.PAYMENT_FAILED, "Payment verification mismatch");
        }

        OffsetDateTime now = OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC);
        String providerStatus = providerPayment.status() != null
                ? providerPayment.status().trim().toLowerCase()
                : "";

        if ("failed".equals(providerStatus)) {
            markFailedInternal(payment, providerPayment.paymentId(), null, "Provider reported payment failure", now);
            throw new ApiException(ErrorCode.PAYMENT_FAILED, "Payment was declined by provider");
        }

        if (!"captured".equals(providerStatus)) {
            if (payment.getStatus() == PaymentStatus.CREATED) {
                acquireInFlightLock(sessionId, payment.getId());
                payment.setStatus(PaymentStatus.PROCESSING);
                payment.setCheckoutStartedAt(now);
            }
            payment.setProviderPaymentId(providerPayment.paymentId());
            payment.setMethod(mapMethod(providerPayment.method()));
            payment.setStatusChangedAt(now);
            Payment saved = paymentRepository.save(payment);
            return toPaymentResponse(saved, null, null);
        }

        PaymentResponse result = finalizeCapturedPayment(
                session, payment, providerPayment, null, now);
        return result;
    }

    @Transactional(readOnly = true)
    public PaymentResponse getPayment(UUID tenantId, UUID sessionId, UUID paymentId) {
        Payment payment = paymentRepository.findByTenantIdAndId(tenantId, paymentId)
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Payment not found"));
        if (!payment.getSessionId().equals(sessionId)) {
            throw new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Payment not found");
        }
        CustomerSession session = customerSessionRepository.findByTenantIdAndId(tenantId, sessionId).orElse(null);
        return toPaymentResponse(payment, null, resolveOrderViewTokenIfEnded(session));
    }

    @Transactional
    public PaymentResponse settleOffline(
            UUID tenantId,
            UUID sessionId,
            StaffActor actor,
            OfflineSettleRequest request,
            String idempotencyKey
    ) {
        CustomerSession session = customerSessionRepository.lockByTenantIdAndId(tenantId, sessionId)
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Session not found"));
        UUID venueId = session.getVenueId();
        if (actor != null && !canAccessVenue(actor, venueId)) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "Staff member is not scoped to this venue");
        }

        if (!locationSettingsQueryPort.isOfflineSettlementEnabled(tenantId, venueId)) {
            throw new ApiException(ErrorCode.FEATURE_DISABLED,
                    "Offline settlement is disabled for this venue");
        }

        if (session.getState() != SessionState.ACTIVE) {
            throw new ApiException(ErrorCode.SESSION_NOT_ACTIVE, "Customer session is not active");
        }

        String effectiveKey = (idempotencyKey != null && !idempotencyKey.isBlank())
                ? "offline:" + idempotencyKey.trim()
                : "offline:" + sessionId + ":" + UUID.randomUUID().toString().substring(0, 8);
        if (effectiveKey.length() > 64) {
            effectiveKey = effectiveKey.substring(0, 64);
        }

        Optional<Payment> existingByKey = paymentRepository.findByTenantIdAndSessionIdAndIdempotencyKey(
                tenantId, sessionId, effectiveKey);
        if (existingByKey.isPresent()) {
            Payment existing = existingByKey.get();
            ReceiptSummary summary = issuePaymentReceiptSafely(existing);
            return toPaymentResponse(existing, summary != null ? summary.receiptId() : null,
                    resolveOrderViewTokenIfEnded(session));
        }

        Optional<Payment> openPayment = paymentRepository.findByTenantIdAndSessionIdAndStatusIn(
                tenantId, sessionId, OPEN_STATUSES);
        if (openPayment.isPresent() && openPayment.get().getStatus() == PaymentStatus.PROCESSING) {
            throw new ApiException(ErrorCode.PAYMENT_IN_FLIGHT,
                    "Cannot settle offline while an online payment is processing");
        }

        List<BillableOrder> billableOrders = orderBillingQueryPort.findBillableOrders(tenantId, venueId, sessionId);
        long outstandingPaise = billableOrders.stream().mapToLong(BillableOrder::unpaidPaise).sum();
        if (outstandingPaise <= 0L) {
            throw new ApiException(ErrorCode.ORDER_NOT_PAYABLE, "There is no outstanding amount to pay");
        }

        List<BillAllocator.Allocation> allocations = BillAllocator.allocate(
                outstandingPaise,
                billableOrders.stream()
                        .filter(o -> o.unpaidPaise() > 0L)
                        .map(o -> new BillAllocator.UnpaidOrder(o.orderId(), o.unpaidPaise()))
                        .toList()
        );

        OffsetDateTime now = OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC);
        if (openPayment.isPresent() && openPayment.get().getStatus() == PaymentStatus.CREATED) {
            Payment openCreated = openPayment.get();
            openCreated.setStatus(PaymentStatus.CANCELLED);
            openCreated.setStatusChangedAt(now);
            paymentRepository.save(openCreated);
            paymentRepository.flush();
        }

        UUID actorId = actor != null ? actor.userId() : null;
        Payment saved = paymentRepository.save(Payment.builder()
                .tenantId(tenantId)
                .venueId(venueId)
                .sessionId(sessionId)
                .provider(PaymentProviderType.OFFLINE)
                .amountPaise(outstandingPaise)
                .currency(properties.getPayment().getCurrency())
                .status(PaymentStatus.PAID)
                .refundedPaise(0L)
                .method(request.method())
                .offlineReference(request.reference().trim())
                .offlineReason(request.reason().trim())
                .settledBy(actorId)
                .idempotencyKey(effectiveKey)
                .statusChangedAt(now)
                .paidAt(now)
                .build());

        for (BillAllocator.Allocation allocation : allocations) {
            paymentOrderLinkRepository.save(PaymentOrderLink.builder()
                    .id(new PaymentOrderLinkId(saved.getId(), allocation.orderId()))
                    .tenantId(tenantId)
                    .payment(saved)
                    .amountPaise(allocation.amountPaise())
                    .build());
        }
        paymentRepository.flush();

        metrics.recordPaymentOfflineSettled();
        recordAudit(tenantId, actorId, AuditEventType.OFFLINE_SETTLEMENT, Map.of(
                "paymentId", saved.getId().toString(),
                "sessionId", sessionId.toString(),
                "amountPaise", saved.getAmountPaise(),
                "method", saved.getMethod().name()
        ));
        emitOutbox(tenantId, venueId, saved.getId(), "payment.succeeded", actorId, now.toInstant(), Map.of(
                "paymentId", saved.getId().toString(),
                "sessionId", sessionId.toString(),
                "amountPaise", saved.getAmountPaise(),
                "provider", PaymentProviderType.OFFLINE.name(),
                "method", saved.getMethod().name()
        ));

        ReceiptSummary receipt = issuePaymentReceiptSafely(saved);
        Optional<SessionView> closed = transactionCompleteHandler.onTransactionComplete(tenantId, sessionId);
        String orderViewToken = closed.map(view -> orderViewTokenService.issueForClosedSession(
                        sessionId, tenantId, view.endedAt()))
                .orElse(null);

        return toPaymentResponse(saved, receipt != null ? receipt.receiptId() : null, orderViewToken);
    }

    @Transactional(readOnly = true)
    public StaffPaymentResponse getStaffPaymentDetail(UUID tenantId, UUID paymentId, StaffActor actor) {
        Payment payment = paymentRepository.findByTenantIdAndId(tenantId, paymentId)
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Payment not found"));
        if (actor != null && !canAccessVenue(actor, payment.getVenueId())) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "Staff member is not scoped to this venue");
        }
        return toStaffPaymentResponse(payment);
    }

    @Transactional
    public StaffPaymentResponse reverifyPayment(UUID tenantId, UUID paymentId, StaffActor actor) {
        Payment payment = paymentRepository.lockByTenantIdAndId(tenantId, paymentId)
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Payment not found"));
        if (actor != null && !canAccessVenue(actor, payment.getVenueId())) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "Staff member is not scoped to this venue");
        }
        if (payment.getProvider() == PaymentProviderType.OFFLINE
                || payment.getProviderPaymentId() == null
                || payment.getProviderPaymentId().isBlank()) {
            return toStaffPaymentResponse(payment);
        }

        ProviderPayment providerPayment;
        try {
            providerPayment = paymentProvider.fetchPayment(payment.getProviderPaymentId());
        } catch (ProviderException ex) {
            throw new ApiException(ErrorCode.PAYMENT_PROVIDER_ERROR, "Unable to reverify payment with provider");
        }

        OffsetDateTime now = OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC);
        UUID actorId = actor != null ? actor.userId() : null;
        if (providerPayment != null && "captured".equalsIgnoreCase(providerPayment.status())) {
            if (payment.getAmountPaise() != providerPayment.amountPaise()) {
                payment.setNeedsReview(true);
                payment.setReviewNote("Provider captured amount differs from local payment");
                paymentRepository.save(payment);
                emitOutbox(tenantId, payment.getVenueId(), payment.getId(), "payment.needs_review",
                        actorId, now.toInstant(), Map.of("paymentId", payment.getId().toString()));
            } else if (payment.getStatus() == PaymentStatus.CREATED
                    || payment.getStatus() == PaymentStatus.PROCESSING) {
                CustomerSession session = customerSessionRepository
                        .lockByTenantIdAndId(tenantId, payment.getSessionId())
                        .orElse(null);
                if (session != null && session.getState() == SessionState.ACTIVE) {
                    finalizeCapturedPayment(session, payment, providerPayment, actorId, now);
                } else {
                    payment.setNeedsReview(true);
                    payment.setReviewNote("Captured on closed session during recovery check");
                    paymentRepository.save(payment);
                }
            }
        } else if (providerPayment != null
                && "failed".equalsIgnoreCase(providerPayment.status())
                && (payment.getStatus() == PaymentStatus.CREATED || payment.getStatus() == PaymentStatus.PROCESSING)) {
            markFailedInternal(payment, providerPayment.paymentId(), actorId, "Reverify confirmed failure", now);
        }

        recordAudit(tenantId, actorId, AuditEventType.RECOVERY_ACTION, Map.of(
                "action", "PAYMENT_REVERIFY",
                "paymentId", payment.getId().toString(),
                "status", payment.getStatus().name()
        ));
        return toStaffPaymentResponse(payment);
    }

    /**
     * Handles verified payment webhooks inside the webhook consumer transaction.
     */
    @Transactional
    public void applyWebhookPaymentEvent(
            PaymentProviderType providerType,
            String eventType,
            String providerOrderId,
            String providerPaymentId
    ) {
        Payment payment = findPaymentForWebhook(providerType, providerOrderId, providerPaymentId).orElse(null);
        if (payment == null) {
            log.debug("Webhook referenced unknown payment [provider={}, eventType={}]", providerType, eventType);
            return;
        }
        Payment locked = paymentRepository.lockByTenantIdAndId(payment.getTenantId(), payment.getId()).orElse(null);
        if (locked == null) {
            return;
        }

        OffsetDateTime now = OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC);
        switch (eventType) {
            case "payment.authorized" -> {
                if (locked.getProviderPaymentId() == null && providerPaymentId != null) {
                    locked.setProviderPaymentId(providerPaymentId);
                }
                if (locked.getStatus() == PaymentStatus.CREATED) {
                    locked.setStatus(PaymentStatus.PROCESSING);
                    locked.setCheckoutStartedAt(now);
                }
                locked.setStatusChangedAt(now);
                paymentRepository.save(locked);
            }
            case "payment.captured" -> handleCapturedWebhook(locked, providerPaymentId, now);
            case "payment.failed" -> {
                if (locked.getStatus() == PaymentStatus.CREATED || locked.getStatus() == PaymentStatus.PROCESSING) {
                    markFailedInternal(locked, providerPaymentId, null, "Webhook payment.failed received", now);
                }
            }
            default -> {
                // Handled by caller
            }
        }
    }

    @Transactional
    public int expireStalePayments() {
        OffsetDateTime now = OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC);
        OffsetDateTime createdCutoff = now.minusMinutes(properties.getPayment().getCreatedTtlMinutes());
        OffsetDateTime processingCutoff = now.minusMinutes(properties.getPayment().getCheckoutTimeoutMinutes());
        int changed = 0;

        for (Payment created : paymentRepository.findByStatusAndCreatedAtBefore(PaymentStatus.CREATED, createdCutoff)) {
            Payment locked = paymentRepository.lockByTenantIdAndId(created.getTenantId(), created.getId()).orElse(null);
            if (locked != null && locked.getStatus() == PaymentStatus.CREATED) {
                locked.setStatus(PaymentStatus.CANCELLED);
                locked.setStatusChangedAt(now);
                paymentRepository.save(locked);
                releaseInFlightLock(locked.getSessionId());
                metrics.recordPaymentTimeout();
                recordAudit(locked.getTenantId(), null, AuditEventType.PAYMENT_CANCELLED, Map.of(
                        "paymentId", locked.getId().toString(),
                        "reason", "CREATED_TTL_EXPIRED"
                ));
                emitOutbox(locked.getTenantId(), locked.getVenueId(), locked.getId(), "payment.cancelled",
                        null, now.toInstant(), Map.of("paymentId", locked.getId().toString()));
                changed++;
            }
        }

        for (Payment processing : paymentRepository.findByStatusAndCheckoutStartedAtBefore(
                PaymentStatus.PROCESSING, processingCutoff)) {
            Payment locked = paymentRepository.lockByTenantIdAndId(processing.getTenantId(), processing.getId())
                    .orElse(null);
            if (locked == null || locked.getStatus() != PaymentStatus.PROCESSING) {
                continue;
            }
            if (tryResolveCapturedBeforeTimeout(locked, now)) {
                changed++;
                continue;
            }
            markFailedInternal(locked, locked.getProviderPaymentId(), null, "Checkout timed out", now);
            metrics.recordPaymentTimeout();
            changed++;
        }

        return changed;
    }

    private boolean tryResolveCapturedBeforeTimeout(Payment locked, OffsetDateTime now) {
        if (locked.getProviderPaymentId() == null || locked.getProviderPaymentId().isBlank()) {
            return false;
        }
        try {
            ProviderPayment pp = paymentProvider.fetchPayment(locked.getProviderPaymentId());
            if (pp != null && "captured".equalsIgnoreCase(pp.status())) {
                CustomerSession session = customerSessionRepository
                        .lockByTenantIdAndId(locked.getTenantId(), locked.getSessionId())
                        .orElse(null);
                if (session != null && session.getState() == SessionState.ACTIVE
                        && pp.amountPaise() == locked.getAmountPaise()) {
                    finalizeCapturedPayment(session, locked, pp, null, now);
                } else {
                    locked.setNeedsReview(true);
                    locked.setReviewNote("Captured at provider before timeout cleanup on non-active session");
                    paymentRepository.save(locked);
                    emitOutbox(locked.getTenantId(), locked.getVenueId(), locked.getId(), "payment.needs_review",
                            null, now.toInstant(), Map.of("paymentId", locked.getId().toString()));
                }
                return true;
            }
        } catch (ProviderException ex) {
            log.warn("Provider check during timeout skipped [paymentId={}]: {}",
                    locked.getId(), ex.getClass().getSimpleName());
        }
        return false;
    }

    private void handleCapturedWebhook(Payment payment, String providerPaymentId, OffsetDateTime now) {
        if (providerPaymentId == null || providerPaymentId.isBlank()) {
            payment.setNeedsReview(true);
            payment.setReviewNote("Captured webhook missing providerPaymentId");
            paymentRepository.save(payment);
            emitOutbox(payment.getTenantId(), payment.getVenueId(), payment.getId(), "payment.needs_review",
                    null, now.toInstant(), Map.of("paymentId", payment.getId().toString()));
            return;
        }

        ProviderPayment verified;
        try {
            verified = paymentProvider.fetchPayment(providerPaymentId);
        } catch (ProviderException ex) {
            throw new IllegalStateException("Provider verification unavailable for webhook", ex);
        }

        if (verified == null
                || !"captured".equalsIgnoreCase(verified.status())
                || verified.amountPaise() != payment.getAmountPaise()
                || !Objects.equals(payment.getProviderOrderId(), verified.orderId())) {
            payment.setNeedsReview(true);
            payment.setReviewNote("Webhook capture could not be reconciled cleanly with provider");
            paymentRepository.save(payment);
            metrics.recordPaymentOutcome("needs_review");
            emitOutbox(payment.getTenantId(), payment.getVenueId(), payment.getId(), "payment.needs_review",
                    null, now.toInstant(), Map.of("paymentId", payment.getId().toString()));
            return;
        }

        if (payment.getStatus() == PaymentStatus.PAID) {
            issuePaymentReceiptSafely(payment);
            return;
        }

        CustomerSession session = customerSessionRepository
                .lockByTenantIdAndId(payment.getTenantId(), payment.getSessionId())
                .orElse(null);

        boolean latePayment = (payment.getStatus() == PaymentStatus.FAILED
                || payment.getStatus() == PaymentStatus.CANCELLED
                || session == null
                || session.getState() != SessionState.ACTIVE);

        if (latePayment) {
            payment.setProviderPaymentId(verified.paymentId());
            payment.setNeedsReview(true);
            payment.setReviewNote("Late payment captured after terminal payment or closed session");
            paymentRepository.save(payment);
            metrics.recordPaymentOutcome("needs_review");
            emitOutbox(payment.getTenantId(), payment.getVenueId(), payment.getId(), "payment.needs_review",
                    null, now.toInstant(), Map.of(
                            "paymentId", payment.getId().toString(),
                            "sessionId", payment.getSessionId().toString(),
                            "reason", "LATE_CAPTURE"
                    ));
            return;
        }

        finalizeCapturedPayment(session, payment, verified, null, now);
    }

    private PaymentResponse finalizeCapturedPayment(
            CustomerSession session,
            Payment payment,
            ProviderPayment providerPayment,
            UUID actorId,
            OffsetDateTime now
    ) {
        if (payment.getStatus() == PaymentStatus.CREATED) {
            payment.setStatus(PaymentStatus.PROCESSING);
            payment.setCheckoutStartedAt(now);
        }
        payment.setProviderPaymentId(providerPayment.paymentId());
        payment.setMethod(mapMethod(providerPayment.method()));
        payment.setStatus(PaymentStatus.PAID);
        payment.setPaidAt(now);
        payment.setStatusChangedAt(now);
        Payment saved = paymentRepository.save(payment);
        paymentRepository.flush();

        releaseInFlightLock(session.getId());

        metrics.recordPaymentPaid();
        recordAudit(saved.getTenantId(), actorId, AuditEventType.PAYMENT_SUCCEEDED, Map.of(
                "paymentId", saved.getId().toString(),
                "sessionId", saved.getSessionId().toString(),
                "amountPaise", saved.getAmountPaise(),
                "provider", saved.getProvider().name()
        ));
        emitOutbox(saved.getTenantId(), saved.getVenueId(), saved.getId(), "payment.succeeded",
                actorId, now.toInstant(), Map.of(
                        "paymentId", saved.getId().toString(),
                        "sessionId", saved.getSessionId().toString(),
                        "amountPaise", saved.getAmountPaise()
                ));

        ReceiptSummary receipt = issuePaymentReceiptSafely(saved);
        Optional<SessionView> closed = transactionCompleteHandler.onTransactionComplete(
                saved.getTenantId(), saved.getSessionId());
        if (closed.isEmpty() && orderCompletionPort != null && session.getState() == SessionState.ENDED_PAID) {
            orderCompletionPort.completeServedOrders(saved.getTenantId(), saved.getSessionId());
        }
        String orderViewToken = closed
                .map(v -> orderViewTokenService.issueForClosedSession(session.getId(), session.getTenantId(), v.endedAt()))
                .orElseGet(() -> resolveOrderViewTokenIfEnded(session));

        return toPaymentResponse(saved, receipt != null ? receipt.receiptId() : null, orderViewToken);
    }

    private void markFailedInternal(
            Payment payment,
            String providerPaymentId,
            UUID actorId,
            String reason,
            OffsetDateTime now
    ) {
        if (providerPaymentId != null && !providerPaymentId.isBlank() && payment.getProviderPaymentId() == null) {
            payment.setProviderPaymentId(providerPaymentId);
        }
        payment.setStatus(PaymentStatus.FAILED);
        payment.setStatusChangedAt(now);
        Payment saved = paymentRepository.save(payment);
        paymentRepository.flush();
        releaseInFlightLock(saved.getSessionId());

        metrics.recordPaymentFailed();
        recordAudit(saved.getTenantId(), actorId, AuditEventType.PAYMENT_FAILED, Map.of(
                "paymentId", saved.getId().toString(),
                "sessionId", saved.getSessionId().toString(),
                "reason", reason
        ));
        emitOutbox(saved.getTenantId(), saved.getVenueId(), saved.getId(), "payment.failed",
                actorId, now.toInstant(), Map.of(
                        "paymentId", saved.getId().toString(),
                        "sessionId", saved.getSessionId().toString()
                ));
    }

    private Optional<Payment> findPaymentForWebhook(
            PaymentProviderType provider,
            String providerOrderId,
            String providerPaymentId
    ) {
        Optional<Payment> match = findPaymentByProviderAndIds(provider, providerOrderId, providerPaymentId);
        if (match.isEmpty() && provider == PaymentProviderType.RAZORPAY
                && "fake".equalsIgnoreCase(properties.getPayment().getProvider())) {
            match = findPaymentByProviderAndIds(PaymentProviderType.FAKE, providerOrderId, providerPaymentId);
        }
        return match;
    }

    private Optional<Payment> findPaymentByProviderAndIds(
            PaymentProviderType provider,
            String providerOrderId,
            String providerPaymentId
    ) {
        if (providerPaymentId != null && !providerPaymentId.isBlank()) {
            Optional<Payment> byPay = paymentRepository.findByProviderAndProviderPaymentId(provider, providerPaymentId);
            if (byPay.isPresent()) {
                return byPay;
            }
        }
        if (providerOrderId != null && !providerOrderId.isBlank()) {
            return paymentRepository.findByProviderAndProviderOrderId(provider, providerOrderId);
        }
        return Optional.empty();
    }

    private CustomerSession lockActiveSession(UUID tenantId, UUID venueId, UUID sessionId) {
        CustomerSession session = lockSession(tenantId, venueId, sessionId);
        if (session.getState() != SessionState.ACTIVE) {
            throw new ApiException(ErrorCode.SESSION_NOT_ACTIVE, "Customer session is not active");
        }
        return session;
    }

    private CustomerSession lockSession(UUID tenantId, UUID venueId, UUID sessionId) {
        CustomerSession session = customerSessionRepository.lockByTenantIdAndId(tenantId, sessionId)
                .orElseThrow(() -> new ApiException(ErrorCode.SESSION_NOT_FOUND, "Session not found"));
        if (venueId != null && !venueId.equals(session.getVenueId())) {
            throw new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Session not found");
        }
        return session;
    }

    private Payment lockOwnedPayment(UUID tenantId, UUID venueId, UUID sessionId, UUID paymentId) {
        Payment payment = paymentRepository.findByTenantIdAndVenueIdAndIdForUpdate(tenantId, venueId, paymentId)
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Payment not found"));
        if (!payment.getSessionId().equals(sessionId)) {
            throw new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Payment not found");
        }
        return payment;
    }

    private void acquireInFlightLock(UUID sessionId, UUID paymentId) {
        if (redisTemplate == null) {
            return;
        }
        var ops = redisTemplate.opsForValue();
        if (ops == null) {
            return;
        }
        String key = inFlightRedisKey(sessionId);
        Duration ttl = Duration.ofMinutes(Math.max(1, properties.getPayment().getCheckoutTimeoutMinutes()));
        try {
            Boolean acquired = ops.setIfAbsent(key, paymentId.toString(), ttl);
            if (Boolean.FALSE.equals(acquired)) {
                String currentHolder = ops.get(key);
                if (!paymentId.toString().equals(currentHolder)) {
                    throw new ApiException(ErrorCode.PAYMENT_IN_FLIGHT,
                            "A payment checkout is already in progress for this session");
                }
            }
        } catch (DataAccessException ex) {
            log.warn("Redis in-flight lock acquisition skipped safely [sessionId={}]: {}",
                    sessionId, ex.getClass().getSimpleName());
        }
    }

    private void releaseInFlightLock(UUID sessionId) {
        if (redisTemplate == null) {
            return;
        }
        try {
            redisTemplate.delete(inFlightRedisKey(sessionId));
        } catch (DataAccessException ex) {
            log.warn("Redis in-flight lock release skipped safely [sessionId={}]: {}",
                    sessionId, ex.getClass().getSimpleName());
        }
    }

    public static String inFlightRedisKey(UUID sessionId) {
        return "pay:inflight:" + sessionId;
    }

    private ReceiptSummary issuePaymentReceiptSafely(Payment payment) {
        if (receiptIssuancePort == null) {
            return null;
        }
        return receiptIssuancePort.issuePaymentReceipt(
                payment.getTenantId(),
                payment.getVenueId(),
                payment.getSessionId(),
                payment.getId()
        );
    }

    private String resolveOrderViewTokenIfEnded(CustomerSession session) {
        if (session == null
                || session.getState() != SessionState.ENDED_PAID
                || session.getEndReason() != SessionEndReason.PAID
                || session.getEndedAt() == null) {
            return null;
        }
        return orderViewTokenService.issueForClosedSession(
                session.getId(),
                session.getTenantId(),
                session.getEndedAt().toInstant()
        );
    }

    private static boolean canAccessVenue(StaffActor actor, UUID venueId) {
        if (actor.roles().contains("TENANT_ADMIN") && actor.venueIds().isEmpty()) {
            return true;
        }
        return actor.venueIds().contains(venueId);
    }

    private PaymentProviderType currentProviderType() {
        String configured = properties.getPayment().getProvider();
        return "razorpay".equalsIgnoreCase(configured != null ? configured.trim() : "")
                ? PaymentProviderType.RAZORPAY
                : PaymentProviderType.FAKE;
    }

    private PaymentMethod mapMethod(String providerMethod) {
        if (providerMethod == null || providerMethod.isBlank()) {
            return null;
        }
        return switch (providerMethod.trim().toLowerCase()) {
            case "upi" -> PaymentMethod.UPI;
            case "card" -> PaymentMethod.CARD;
            case "cash" -> PaymentMethod.CASH;
            default -> PaymentMethod.OTHER;
        };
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
            throw new IllegalStateException("Failed to serialize payment outbox payload", ex);
        }
    }

    private static String currentTraceId() {
        String traceId = TraceIdFilter.getCurrentTraceId();
        return (traceId == null || traceId.isBlank()) ? UUID.randomUUID().toString() : traceId;
    }

    private PaymentResponse toPaymentResponse(Payment payment, UUID receiptId, String orderViewToken) {
        return new PaymentResponse(
                payment.getId(),
                payment.getSessionId(),
                payment.getVenueId(),
                payment.getProvider(),
                payment.getProviderOrderId(),
                payment.getProviderPaymentId(),
                payment.getAmountPaise(),
                payment.getCurrency(),
                payment.getStatus(),
                payment.getRefundedPaise(),
                payment.getMethod(),
                payment.isNeedsReview(),
                payment.getCheckoutStartedAt() != null ? payment.getCheckoutStartedAt().toInstant() : null,
                payment.getPaidAt() != null ? payment.getPaidAt().toInstant() : null,
                payment.getCreatedAt() != null ? payment.getCreatedAt().toInstant() : null,
                receiptId,
                orderViewToken
        );
    }

    private StaffPaymentResponse toStaffPaymentResponse(Payment payment) {
        List<StaffPaymentResponse.OrderAllocationView> allocations = paymentOrderLinkRepository
                .findByTenantIdAndIdPaymentId(payment.getTenantId(), payment.getId())
                .stream()
                .map(link -> new StaffPaymentResponse.OrderAllocationView(
                        link.getId().getOrderId(),
                        link.getAmountPaise()))
                .toList();

        return new StaffPaymentResponse(
                payment.getId(),
                payment.getTenantId(),
                payment.getVenueId(),
                payment.getSessionId(),
                payment.getProvider(),
                payment.getProviderOrderId(),
                payment.getProviderPaymentId(),
                payment.getAmountPaise(),
                payment.getCurrency(),
                payment.getStatus(),
                payment.getRefundedPaise(),
                payment.getMethod(),
                payment.isNeedsReview(),
                payment.getReviewNote(),
                payment.getSettledBy(),
                payment.getCheckoutStartedAt() != null ? payment.getCheckoutStartedAt().toInstant() : null,
                payment.getPaidAt() != null ? payment.getPaidAt().toInstant() : null,
                payment.getCreatedAt() != null ? payment.getCreatedAt().toInstant() : null,
                allocations
        );
    }
}
