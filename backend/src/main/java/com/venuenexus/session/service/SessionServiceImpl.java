package com.venuenexus.session.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.venuenexus.audit.model.AuditEvent;
import com.venuenexus.audit.model.AuditEventType;
import com.venuenexus.audit.service.AuditLogService;
import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.common.filter.TraceIdFilter;
import com.venuenexus.platform.entity.OutboxEvent;
import com.venuenexus.platform.repository.OutboxEventRepository;
import com.venuenexus.port.CartPort;
import com.venuenexus.port.OrderCompletionPort;
import com.venuenexus.port.PaymentStatusQueryPort;
import com.venuenexus.port.ResourcePort;
import com.venuenexus.port.SessionBillPort;
import com.venuenexus.security.StaffRole;
import com.venuenexus.session.api.EndReason;
import com.venuenexus.session.api.CreatePendingCommand;
import com.venuenexus.session.api.PendingSession;
import com.venuenexus.session.api.PendingSessionItem;
import com.venuenexus.session.api.PendingSessionPage;
import com.venuenexus.session.api.RejectReason;
import com.venuenexus.session.api.SessionView;
import com.venuenexus.session.api.StaffActor;
import com.venuenexus.session.config.SessionProperties;
import com.venuenexus.session.domain.EndReasonMapping;
import com.venuenexus.session.domain.InvalidSessionTransitionException;
import com.venuenexus.session.domain.SessionTransitions;
import com.venuenexus.session.entity.CustomerSession;
import com.venuenexus.session.entity.SessionEndReason;
import com.venuenexus.session.entity.SessionState;
import com.venuenexus.session.repository.CustomerSessionRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.persistence.OptimisticLockException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Authoritative writer of {@code customer_session.state} transitions, aligned with Phase 4's
 * 7-state entity model, payment-in-flight protection, audit log chain, and transactional outbox.
 */
@Service
public class SessionServiceImpl implements SessionService {

    private static final Logger log = LoggerFactory.getLogger(SessionServiceImpl.class);
    private static final String AGGREGATE_TYPE = "CUSTOMER_SESSION";
    private static final String METRIC_SESSION_STATE_TOTAL = "session_state_total";
    private static final ObjectMapper JSON = new ObjectMapper();

    private final CustomerSessionRepository repository;
    private final AuditLogService auditLogService;
    private final OutboxEventRepository outboxEventRepository;
    private final ResourcePort resourcePort;
    private final CartPort cartPort;
    private final SessionBillPort sessionBillPort;
    private final SessionAccessPolicy accessPolicy;
    private final SessionRevocationRegistry revocationRegistry;
    private final SessionProperties properties;
    private final MeterRegistry meterRegistry;
    private final Clock clock;
    private final PaymentInFlightGuard paymentInFlightGuard;
    private final PaymentStatusQueryPort paymentStatusQueryPort;
    private final OrderCompletionPort orderCompletionPort;
    private SessionCredentialIssuer credentialIssuer;

    public SessionServiceImpl(
            CustomerSessionRepository repository,
            AuditLogService auditLogService,
            OutboxEventRepository outboxEventRepository,
            ResourcePort resourcePort,
            CartPort cartPort,
            SessionBillPort sessionBillPort,
            SessionAccessPolicy accessPolicy,
            SessionRevocationRegistry revocationRegistry,
            SessionProperties properties,
            MeterRegistry meterRegistry,
            Clock clock,
            PaymentInFlightGuard paymentInFlightGuard,
            PaymentStatusQueryPort paymentStatusQueryPort,
            OrderCompletionPort orderCompletionPort
    ) {
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
        this.auditLogService = Objects.requireNonNull(auditLogService, "auditLogService must not be null");
        this.outboxEventRepository = Objects.requireNonNull(outboxEventRepository, "outboxEventRepository must not be null");
        this.resourcePort = Objects.requireNonNull(resourcePort, "resourcePort must not be null");
        this.cartPort = Objects.requireNonNull(cartPort, "cartPort must not be null");
        this.sessionBillPort = sessionBillPort;
        this.accessPolicy = Objects.requireNonNull(accessPolicy, "accessPolicy must not be null");
        this.revocationRegistry = Objects.requireNonNull(revocationRegistry, "revocationRegistry must not be null");
        this.properties = Objects.requireNonNull(properties, "properties must not be null");
        this.meterRegistry = Objects.requireNonNull(meterRegistry, "meterRegistry must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        this.paymentInFlightGuard = Objects.requireNonNull(paymentInFlightGuard, "paymentInFlightGuard must not be null");
        this.paymentStatusQueryPort = Objects.requireNonNull(paymentStatusQueryPort, "paymentStatusQueryPort must not be null");
        this.orderCompletionPort = orderCompletionPort;
    }

    @Autowired
    public SessionServiceImpl(
            CustomerSessionRepository repository,
            AuditLogService auditLogService,
            OutboxEventRepository outboxEventRepository,
            ResourcePort resourcePort,
            CartPort cartPort,
            ObjectProvider<SessionBillPort> sessionBillPortProvider,
            SessionAccessPolicy accessPolicy,
            SessionRevocationRegistry revocationRegistry,
            SessionProperties properties,
            MeterRegistry meterRegistry,
            Clock clock,
            PaymentInFlightGuard paymentInFlightGuard,
            PaymentStatusQueryPort paymentStatusQueryPort,
            ObjectProvider<OrderCompletionPort> orderCompletionPortProvider
    ) {
        this(
                repository,
                auditLogService,
                outboxEventRepository,
                resourcePort,
                cartPort,
                sessionBillPortProvider != null ? sessionBillPortProvider.getIfAvailable() : null,
                accessPolicy,
                revocationRegistry,
                properties,
                meterRegistry,
                clock,
                paymentInFlightGuard,
                paymentStatusQueryPort,
                orderCompletionPortProvider != null ? orderCompletionPortProvider.getIfAvailable() : null
        );
    }

    @Autowired
    void setCredentialIssuer(SessionCredentialIssuer credentialIssuer) {
        this.credentialIssuer = Objects.requireNonNull(credentialIssuer, "credentialIssuer must not be null");
    }

    @Override
    @Transactional
    public PendingSession createPending(CreatePendingCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        if (repository.findActiveOrPendingByTenantIdAndVenueIdAndMobileHash(
                command.tenantId(), command.venueId(), command.mobileHash()).isPresent()) {
            throw new ApiException(
                    ErrorCode.ACTIVE_SESSION_EXISTS,
                    "An active or pending session already exists for this mobile number at this venue");
        }

        Instant now = clock.instant();
        OffsetDateTime utcNow = OffsetDateTime.ofInstant(now, ZoneOffset.UTC);
        CustomerSession session = CustomerSession.builder()
                .tenantId(command.tenantId())
                .venueId(command.venueId())
                .resourceId(command.resourceId())
                .qrCredentialId(command.qrCredentialId())
                .otpChallengeId(command.otpChallengeId())
                .mobileHash(command.mobileHash())
                .mobileEnc(command.mobileEnc())
                .mobileMasked(command.maskedMobile())
                .state(SessionState.PENDING_STAFF_CONFIRMATION)
                .lastActivityAt(utcNow)
                .expiresAt(utcNow.plusHours(properties.getAbsoluteTimeoutHours()))
                .build();
        CustomerSession saved = repository.saveAndFlush(session);

        Map<String, Object> details = buildSafePayload(saved, null, Map.of());
        String traceId = TraceIdFilter.getCurrentTraceId();
        auditLogService.record(AuditEvent.success(
                saved.getTenantId(),
                null,
                AuditEventType.SESSION_PENDING,
                traceId,
                null,
                details));

        UUID outboxId = UUID.randomUUID();
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("eventId", outboxId.toString());
        envelope.put("eventType", "session.pending");
        envelope.put("eventVersion", 1);
        envelope.put("occurredAt", now.toString());
        envelope.put("tenantId", saved.getTenantId().toString());
        envelope.put("locationId", saved.getVenueId().toString());
        envelope.put("traceId", traceId);
        envelope.put("actor", Map.of("type", "SYSTEM"));
        envelope.put("payload", details);
        outboxEventRepository.save(OutboxEvent.builder()
                .tenantId(saved.getTenantId())
                .locationId(saved.getVenueId())
                .eventType("session.pending")
                .aggregateType(AGGREGATE_TYPE)
                .aggregateId(saved.getId().toString())
                .payload(serializeJson(envelope))
                .status("PENDING")
                .attempts(0)
                .createdAt(utcNow)
                .build());
        incrementStateMetric(SessionState.PENDING_STAFF_CONFIRMATION);

        SessionCredentialIssuer issuer = Objects.requireNonNull(
                credentialIssuer, "Session credential issuer is not configured");
        String credential = issuer.issue(
                saved.getId(),
                saved.getTenantId(),
                saved.getResourceId(),
                saved.getExpiresAt().toInstant());
        return new PendingSession(saved.getId(), credential, saved.getExpiresAt().toInstant());
    }

    @Override
    @Transactional
    public SessionView confirm(UUID tenantId, UUID sessionId, StaffActor actor) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(sessionId, "sessionId must not be null");
        Objects.requireNonNull(actor, "actor must not be null");

        CustomerSession session = loadTenantSessionForUpdate(tenantId, sessionId);
        accessPolicy.assertCanActOnVenueSession(actor, session.getTenantId(), session.getVenueId());

        ResourcePort.ResourceInfo resource = resourcePort.find(tenantId, session.getResourceId())
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Resource not found"));
        if (resource.status() == ResourcePort.ResourceStatus.OUT_OF_SERVICE) {
            throw new ApiException(ErrorCode.SESSION_CANNOT_CLOSE, "Resource is out of service");
        }

        Instant now = clock.instant();
        CustomerSession saved = applyAndRecordTransition(
                session,
                SessionState.ACTIVE,
                null,
                actor.userId(),
                AuditEventType.SESSION_ACTIVATED,
                "session.activated",
                Map.of(),
                now
        );
        return SessionTransitions.toView(saved);
    }

    @Override
    @Transactional
    public SessionView reject(UUID tenantId, UUID sessionId, StaffActor actor, RejectReason reason) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(sessionId, "sessionId must not be null");
        Objects.requireNonNull(actor, "actor must not be null");

        CustomerSession session = loadTenantSessionForUpdate(tenantId, sessionId);
        accessPolicy.assertCanActOnVenueSession(actor, session.getTenantId(), session.getVenueId());

        RejectReason effectiveReason = reason != null ? reason : RejectReason.OTHER;
        Instant now = clock.instant();
        CustomerSession saved = applyAndRecordTransition(
                session,
                SessionState.REVOKED,
                SessionEndReason.REJECTED,
                actor.userId(),
                AuditEventType.SESSION_REJECTED,
                "session.ended",
                Map.of("rejectReason", effectiveReason.name()),
                now
        );
        revokeCredentialAfterCommit(saved.getId(), toInstant(saved.getExpiresAt()));
        completeServedOrders(saved);
        return SessionTransitions.toView(saved);
    }

    /**
     * Locks the session row with {@code FOR UPDATE} before initiating checkout,
     * rejecting any non-ACTIVE session with {@code 403 SESSION_NOT_ACTIVE}.
     */
    @Transactional
    public SessionView lockActiveSessionForCheckout(UUID tenantId, UUID sessionId) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(sessionId, "sessionId must not be null");

        CustomerSession session = loadTenantSessionForUpdate(tenantId, sessionId);
        if (session.getState() != SessionState.ACTIVE) {
            throw new ApiException(ErrorCode.SESSION_NOT_ACTIVE, "Cannot start checkout for a non-active session");
        }
        return SessionTransitions.toView(session);
    }

    @Override
    @Transactional
    public SessionView endManual(UUID tenantId, UUID sessionId) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(sessionId, "sessionId must not be null");

        CustomerSession session = loadTenantSessionForUpdate(tenantId, sessionId);
        if (SessionTransitions.isClosed(session.getState())) {
            return SessionTransitions.toView(session);
        }
        paymentInFlightGuard.assertNoPaymentInFlight(sessionId);

        Instant now = clock.instant();
        CustomerSession saved = applyAndRecordTransition(
                session,
                SessionState.ENDED_MANUAL,
                SessionEndReason.MANUAL,
                null,
                AuditEventType.SESSION_ENDED,
                "session.ended",
                Map.of(),
                now
        );
        cartPort.clear(saved.getTenantId(), saved.getId());
        revokeCredentialAfterCommit(saved.getId(), toInstant(saved.getExpiresAt()));
        completeServedOrders(saved);
        return SessionTransitions.toView(saved);
    }

    @Override
    @Transactional
    public SessionView endAfterPayment(UUID tenantId, UUID sessionId) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(sessionId, "sessionId must not be null");

        CustomerSession session = loadTenantSessionForUpdate(tenantId, sessionId);
        if (SessionTransitions.isClosed(session.getState())) {
            return SessionTransitions.toView(session);
        }
        SessionTransitions.assertAllowed(session.getState(), SessionState.ENDED_PAID, SessionEndReason.PAID);
        paymentInFlightGuard.assertNoPaymentInFlight(sessionId);

        if (sessionBillPort == null) {
            throw new ApiException(ErrorCode.SESSION_CANNOT_CLOSE, "Session bill balance cannot be verified");
        }
        long outstanding = sessionBillPort.outstanding(tenantId, sessionId);
        if (outstanding != 0L) {
            throw new InvalidSessionTransitionException("Cannot close session while bill balance is unpaid");
        }

        Instant now = clock.instant();
        CustomerSession saved = applyAndRecordTransition(
                session,
                SessionState.ENDED_PAID,
                SessionEndReason.PAID,
                null,
                AuditEventType.SESSION_CLOSED_AUTO,
                "session.paid_closed",
                Map.of(),
                now
        );
        cartPort.clear(saved.getTenantId(), saved.getId());
        completeServedOrders(saved);
        markPaidHandoffAfterCommit(saved.getId());
        return SessionTransitions.toView(saved);
    }

    /**
     * Supervisor recovery close table ({@code POST /api/v1/staff/sessions/{id}/close}).
     */
    @Override
    @Transactional
    public SessionView closeBySupervisor(UUID tenantId, UUID sessionId, StaffActor actor, String reason) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(sessionId, "sessionId must not be null");
        Objects.requireNonNull(actor, "actor must not be null");
        if (reason == null || reason.isBlank()) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Reason is required to close a session");
        }

        CustomerSession session = loadTenantSessionForUpdate(tenantId, sessionId);
        accessPolicy.assertCanActOnVenueSession(actor, session.getTenantId(), session.getVenueId());
        accessPolicy.assertCanRecoverSession(actor);
        if (SessionTransitions.isClosed(session.getState())) {
            return SessionTransitions.toView(session);
        }

        if (paymentInFlightGuard.isPaymentInFlight(sessionId)) {
            PaymentStatusQueryPort.BeforeCloseResolution resolution =
                    paymentStatusQueryPort.resolveBeforeClose(tenantId, sessionId);
            if (resolution != PaymentStatusQueryPort.BeforeCloseResolution.NOT_CAPTURED
                    || paymentInFlightGuard.isPaymentInFlight(sessionId)) {
                throw new ApiException(
                        ErrorCode.PAYMENT_IN_FLIGHT,
                        "Cannot close session while a payment is processing or status is unconfirmed"
                );
            }
        }

        Instant now = clock.instant();
        CustomerSession saved = applyAndRecordTransition(
                session,
                SessionState.REVOKED,
                SessionEndReason.REVOKED,
                actor.userId(),
                AuditEventType.RECOVERY_ACTION,
                "session.ended",
                Map.of("action", "CLOSE_SESSION", "reason", reason.trim()),
                now
        );
        cartPort.clear(saved.getTenantId(), saved.getId());
        revokeCredentialAfterCommit(saved.getId(), toInstant(saved.getExpiresAt()));
        completeServedOrders(saved);
        return SessionTransitions.toView(saved);
    }

    /**
     * Revokes a customer's read-only order-view credential ({@code POST /api/v1/staff/sessions/{id}/order-view/revoke}).
     */
    @Override
    @Transactional
    public void revokeOrderViewToken(UUID tenantId, UUID sessionId, StaffActor actor, String reason) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(sessionId, "sessionId must not be null");
        Objects.requireNonNull(actor, "actor must not be null");
        if (reason == null || reason.isBlank()) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Reason is required to revoke order-view access");
        }

        CustomerSession session = loadTenantSession(tenantId, sessionId);
        accessPolicy.assertCanActOnVenueSession(actor, session.getTenantId(), session.getVenueId());
        accessPolicy.assertCanRecoverSession(actor);

        String jti = OrderViewTokenService.jtiForSession(sessionId);
        Instant baseTime = session.getEndedAt() != null ? session.getEndedAt().toInstant() : clock.instant();
        Instant orderViewExp = baseTime.plus(properties.getOrderViewTtlMinutes(), ChronoUnit.MINUTES);

        auditLogService.record(AuditEvent.success(
                session.getTenantId(),
                actor.userId(),
                AuditEventType.RECOVERY_ACTION,
                TraceIdFilter.getCurrentTraceId(),
                null,
                Map.of(
                        "action", "REVOKE_ORDER_VIEW",
                        "sessionId", sessionId.toString(),
                        "venueId", session.getVenueId().toString(),
                        "reason", reason.trim()
                )
        ));

        Runnable action = () -> {
            try {
                revocationRegistry.revokeOrderView(jti, orderViewExp);
            } catch (RuntimeException ex) {
                log.warn("Failed to write order-view revocation marker after commit [sessionId={}]: {}",
                        sessionId, ex.getClass().getSimpleName());
            }
        };
        runAfterCommitOrNow(action);
    }

    @Override
    @Transactional
    public int revokeByQrCredential(UUID tenantId, UUID qrCredentialId) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(qrCredentialId, "qrCredentialId must not be null");

        List<CustomerSession> openSessions = repository.findByTenantIdAndQrCredentialIdAndStateIn(
                tenantId,
                qrCredentialId,
                List.of(SessionState.PENDING_OTP, SessionState.PENDING_STAFF_CONFIRMATION, SessionState.ACTIVE)
        );
        return revokeOpenSessions(openSessions, "QR_REVOKED");
    }

    @Override
    @Transactional
    public int revokeByResource(UUID tenantId, UUID resourceId) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(resourceId, "resourceId must not be null");

        List<CustomerSession> openSessions = repository.findByTenantIdAndResourceIdAndStateIn(
                tenantId,
                resourceId,
                List.of(SessionState.PENDING_OTP, SessionState.PENDING_STAFF_CONFIRMATION, SessionState.ACTIVE)
        );
        return revokeOpenSessions(openSessions, "RESOURCE_REVOKED");
    }

    private int revokeOpenSessions(List<CustomerSession> openSessions, String trigger) {
        Instant now = clock.instant();
        EndReason mapped = EndReasonMapping.forResourceRevocation();
        SessionEndReason entityReason = SessionTransitions.toEntityEndReason(mapped);
        SessionState targetState = SessionTransitions.entityStateForEndReason(entityReason);

        int closedCount = 0;
        for (CustomerSession session : openSessions) {
            CustomerSession saved = applyAndRecordTransition(
                    session,
                    targetState,
                    entityReason,
                    null,
                    AuditEventType.SESSION_REVOKED,
                    "session.ended",
                    Map.of("trigger", trigger),
                    now
            );
            cartPort.clear(saved.getTenantId(), saved.getId());
            revokeCredentialAfterCommit(saved.getId(), toInstant(saved.getExpiresAt()));
            completeServedOrders(saved);
            closedCount++;
        }
        return closedCount;
    }

    @Override
    @Transactional(readOnly = true)
    public PendingSessionPage listPending(StaffActor actor, int page, int size) {
        Objects.requireNonNull(actor, "actor must not be null");
        if (actor.roles().contains(StaffRole.PLATFORM_ADMIN.name())) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "Platform admins cannot access venue sessions");
        }
        int safePage = Math.max(0, page);
        int cappedSize = Math.min(Math.max(1, size), 100);
        PageRequest pageable = PageRequest.of(safePage, cappedSize);

        Page<CustomerSession> result;
        if (actor.roles().contains(StaffRole.TENANT_ADMIN.name())) {
            result = repository.findByTenantIdAndStateOrderByCreatedAtAsc(
                    actor.tenantId(), SessionState.PENDING_STAFF_CONFIRMATION, pageable
            );
        } else if (actor.venueIds().isEmpty()) {
            return new PendingSessionPage(List.of(), safePage, cappedSize, 0L, 0);
        } else {
            result = repository.findByTenantIdAndVenueIdInAndStateOrderByCreatedAtAsc(
                    actor.tenantId(), actor.venueIds(), SessionState.PENDING_STAFF_CONFIRMATION, pageable
            );
        }

        List<PendingSessionItem> items = result.getContent().stream()
                .map(session -> {
                    String tableName = resourcePort.find(session.getTenantId(), session.getResourceId())
                            .map(ResourcePort.ResourceInfo::name)
                            .orElse("Unknown");
                    return new PendingSessionItem(
                            session.getId(),
                            tableName,
                            toInstant(session.getCreatedAt()),
                            "******"
                    );
                })
                .toList();

        return new PendingSessionPage(
                items,
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages()
        );
    }

    @Transactional
    public int revokeExpiredPendingBatch(int batchSize) {
        OffsetDateTime cutoff = OffsetDateTime.ofInstant(
                clock.instant().minus(properties.getPendingConfirmationTimeoutMinutes(), ChronoUnit.MINUTES),
                ZoneOffset.UTC);
        List<CustomerSessionRepository.SessionKeyProjection> candidates =
                repository.findExpiredPendingKeys(cutoff, PageRequest.of(0, Math.max(1, batchSize)));
        int closedCount = 0;
        for (CustomerSessionRepository.SessionKeyProjection key : candidates) {
            try {
                if (revokePendingSingle(key.getTenantId(), key.getId())) {
                    closedCount++;
                }
            } catch (InvalidSessionTransitionException ignored) {
                // Concurrently handled.
            }
        }
        return closedCount;
    }

    @Transactional
    public int expireIdleAndAbsoluteBatch(int batchSize) {
        Instant now = clock.instant();
        OffsetDateTime utcNow = OffsetDateTime.ofInstant(now, ZoneOffset.UTC);
        OffsetDateTime idleCutoff = utcNow.minusMinutes(properties.getIdleTimeoutMinutes());
        List<CustomerSessionRepository.SessionKeyProjection> candidates =
                repository.findExpiredActiveKeys(idleCutoff, utcNow, PageRequest.of(0, Math.max(1, batchSize)));
        int closedCount = 0;
        for (CustomerSessionRepository.SessionKeyProjection key : candidates) {
            try {
                if (expireActiveSingle(key.getTenantId(), key.getId(), now)) {
                    closedCount++;
                }
            } catch (InvalidSessionTransitionException ignored) {
                // Concurrently handled.
            }
        }
        return closedCount;
    }

    private boolean expireActiveSingle(UUID tenantId, UUID sessionId, Instant now) {
        CustomerSession session = loadTenantSessionForUpdate(tenantId, sessionId);
        if (session.getState() != SessionState.ACTIVE) {
            return false;
        }
        if (paymentInFlightGuard.isPaymentInFlight(sessionId)) {
            return false;
        }
        boolean absoluteExpired = now.isAfter(session.getExpiresAt().toInstant());
        EndReason mapped = absoluteExpired
                ? EndReasonMapping.forAbsoluteExpiry()
                : EndReasonMapping.forIdleTimeout();
        SessionEndReason entityReason = SessionTransitions.toEntityEndReason(mapped);
        SessionState targetState = SessionTransitions.entityStateForEndReason(entityReason);
        String trigger = absoluteExpired ? "ABSOLUTE_EXPIRY" : "IDLE_TIMEOUT";

        CustomerSession saved = applyAndRecordTransition(
                session,
                targetState,
                entityReason,
                null,
                AuditEventType.SESSION_EXPIRED,
                "session.ended",
                Map.of("trigger", trigger),
                now
        );
        cartPort.clear(saved.getTenantId(), saved.getId());
        revokeCredentialAfterCommit(saved.getId(), toInstant(saved.getExpiresAt()));
        completeServedOrders(saved);
        return true;
    }

    private boolean revokePendingSingle(UUID tenantId, UUID sessionId) {
        CustomerSession session = loadTenantSessionForUpdate(tenantId, sessionId);
        if (session.getState() != SessionState.PENDING_STAFF_CONFIRMATION) {
            return false;
        }
        Instant now = clock.instant();
        EndReason mapped = EndReasonMapping.forPendingConfirmationTimeout();
        SessionEndReason entityReason = SessionTransitions.toEntityEndReason(mapped);
        SessionState targetState = SessionTransitions.entityStateForEndReason(entityReason);

        CustomerSession saved = applyAndRecordTransition(
                session,
                targetState,
                entityReason,
                null,
                AuditEventType.SESSION_PENDING_TIMEOUT,
                "session.ended",
                Map.of("trigger", "PENDING_CONFIRMATION_TIMEOUT"),
                now
        );
        cartPort.clear(saved.getTenantId(), saved.getId());
        revokeCredentialAfterCommit(saved.getId(), toInstant(saved.getExpiresAt()));
        return true;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<SessionView> findSession(UUID tenantId, UUID sessionId) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(sessionId, "sessionId must not be null");
        return repository.findByTenantIdAndId(tenantId, sessionId).map(SessionTransitions::toView);
    }

    @Transactional
    public SessionView expireIdle(UUID tenantId, UUID sessionId) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(sessionId, "sessionId must not be null");

        CustomerSession session = loadTenantSessionForUpdate(tenantId, sessionId);
        if (SessionTransitions.isClosed(session.getState())) {
            return SessionTransitions.toView(session);
        }
        if (paymentInFlightGuard.isPaymentInFlight(sessionId)) {
            return SessionTransitions.toView(session);
        }

        Instant now = clock.instant();
        CustomerSession saved = applyAndRecordTransition(
                session,
                SessionState.EXPIRED,
                SessionEndReason.IDLE,
                null,
                AuditEventType.SESSION_EXPIRED,
                "session.ended",
                Map.of("trigger", "IDLE_TIMEOUT"),
                now
        );
        cartPort.clear(saved.getTenantId(), saved.getId());
        revokeCredentialAfterCommit(saved.getId(), toInstant(saved.getExpiresAt()));
        completeServedOrders(saved);
        return SessionTransitions.toView(saved);
    }

    @Transactional
    public void touchActivity(UUID tenantId, UUID sessionId, Instant activityTime) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(sessionId, "sessionId must not be null");
        Objects.requireNonNull(activityTime, "activityTime must not be null");

        repository.findByTenantIdAndId(tenantId, sessionId).ifPresent(session -> {
            if (session.getState() == SessionState.ACTIVE) {
                OffsetDateTime utcTime = OffsetDateTime.ofInstant(activityTime, ZoneOffset.UTC);
                session.setLastActivityAt(utcTime);
                session.setUpdatedAt(utcTime);
                repository.save(session);
            }
        });
    }

    private void completeServedOrders(CustomerSession saved) {
        if (orderCompletionPort != null) {
            orderCompletionPort.completeServedOrders(saved.getTenantId(), saved.getId());
        }
    }

    private CustomerSession loadTenantSession(UUID tenantId, UUID sessionId) {
        return repository.findByTenantIdAndId(tenantId, sessionId)
                .orElseThrow(() -> new ApiException(ErrorCode.SESSION_NOT_FOUND, "Session not found"));
    }

    private CustomerSession loadTenantSessionForUpdate(UUID tenantId, UUID sessionId) {
        return repository.lockByTenantIdAndId(tenantId, sessionId)
                .orElseThrow(() -> new ApiException(ErrorCode.SESSION_NOT_FOUND, "Session not found"));
    }

    private CustomerSession applyAndRecordTransition(
            CustomerSession session,
            SessionState targetState,
            SessionEndReason endReason,
            UUID actorId,
            AuditEventType auditEventType,
            String outboxEventType,
            Map<String, Object> extraDetails,
            Instant now
    ) {
        SessionTransitions.apply(session, targetState, endReason, actorId, now);

        CustomerSession saved;
        try {
            saved = repository.saveAndFlush(session);
        } catch (ObjectOptimisticLockingFailureException | OptimisticLockException ex) {
            throw new InvalidSessionTransitionException("Session state changed concurrently", ex);
        }

        String traceId = TraceIdFilter.getCurrentTraceId();
        Map<String, Object> details = buildSafePayload(saved, endReason, extraDetails);

        auditLogService.record(AuditEvent.success(
                saved.getTenantId(),
                actorId,
                auditEventType,
                traceId,
                null,
                details
        ));

        UUID outboxId = UUID.randomUUID();
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("eventId", outboxId.toString());
        envelope.put("eventType", outboxEventType);
        envelope.put("eventVersion", 1);
        envelope.put("occurredAt", now.toString());
        envelope.put("tenantId", saved.getTenantId().toString());
        envelope.put("locationId", saved.getVenueId().toString());
        envelope.put("traceId", traceId);
        envelope.put("actor", actorId != null
                ? Map.of("type", "STAFF", "id", actorId.toString())
                : Map.of("type", "SYSTEM"));
        envelope.put("payload", details);

        outboxEventRepository.save(OutboxEvent.builder()
                .tenantId(saved.getTenantId())
                .locationId(saved.getVenueId())
                .eventType(outboxEventType)
                .aggregateType(AGGREGATE_TYPE)
                .aggregateId(saved.getId().toString())
                .payload(serializeJson(envelope))
                .status("PENDING")
                .attempts(0)
                .createdAt(OffsetDateTime.ofInstant(now, ZoneOffset.UTC))
                .build());

        incrementStateMetric(targetState);
        return saved;
    }

    private static Map<String, Object> buildSafePayload(
            CustomerSession session,
            SessionEndReason endReason,
            Map<String, Object> extraDetails
    ) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("sessionId", session.getId().toString());
        details.put("tenantId", session.getTenantId().toString());
        details.put("venueId", session.getVenueId().toString());
        details.put("resourceId", session.getResourceId().toString());
        details.put("state", SessionTransitions.toApiState(session.getState()).name());
        details.put("entityState", session.getState().name());
        if (endReason != null) {
            details.put("endReason", endReason.name());
        }
        if (extraDetails != null && !extraDetails.isEmpty()) {
            details.putAll(extraDetails);
        }
        return Map.copyOf(details);
    }

    private static String serializeJson(Map<String, Object> envelope) {
        try {
            return JSON.writeValueAsString(envelope);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize session outbox envelope", ex);
        }
    }

    private void incrementStateMetric(SessionState targetState) {
        Runnable increment = () -> Counter.builder(METRIC_SESSION_STATE_TOTAL)
                .tag("state", targetState.name())
                .register(meterRegistry)
                .increment();
        runAfterCommitOrNow(increment);
    }

    private void revokeCredentialAfterCommit(UUID sessionId, Instant expiresAt) {
        Runnable action = () -> {
            try {
                revocationRegistry.revoke(sessionId, expiresAt);
            } catch (RuntimeException ex) {
                log.warn("Failed to write session revocation marker after commit [sessionId={}]: {}",
                        sessionId, ex.getClass().getSimpleName());
            }
        };
        runAfterCommitOrNow(action);
    }

    private void markPaidHandoffAfterCommit(UUID sessionId) {
        Duration grace = Duration.ofMinutes(properties.getHandoffGraceMinutes());
        Runnable action = () -> {
            try {
                revocationRegistry.markPaidHandoff(sessionId, grace);
            } catch (RuntimeException ex) {
                log.warn("Failed to write PAID_HANDOFF marker [sessionId={}]; DB grace fallback remains active: {}",
                        sessionId, ex.getClass().getSimpleName());
            }
        };
        runAfterCommitOrNow(action);
    }

    private static void runAfterCommitOrNow(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }

    private static Instant toInstant(OffsetDateTime time) {
        return time == null ? null : time.toInstant();
    }
}
