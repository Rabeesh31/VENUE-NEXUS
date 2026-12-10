package com.venuenexus.session.service;

import com.venuenexus.common.ApiException;
import com.venuenexus.common.ErrorCode;
import com.venuenexus.common.TraceIdFilter;
import com.venuenexus.port.AuditPort;
import com.venuenexus.port.CartPort;
import com.venuenexus.port.OutboxPort;
import com.venuenexus.port.ResourcePort;
import com.venuenexus.port.SessionBillPort;
import com.venuenexus.security.StaffAccessPolicy;
import com.venuenexus.session.api.CreatePendingCommand;
import com.venuenexus.session.api.EndReason;
import com.venuenexus.session.api.PendingSession;
import com.venuenexus.session.api.RejectReason;
import com.venuenexus.session.api.SessionService;
import com.venuenexus.session.api.SessionState;
import com.venuenexus.session.api.SessionView;
import com.venuenexus.session.api.StaffActor;
import com.venuenexus.session.config.SessionProperties;
import com.venuenexus.session.controller.PendingSessionItem;
import com.venuenexus.session.controller.PendingSessionPage;
import com.venuenexus.session.domain.CustomerSession;
import com.venuenexus.session.domain.EndReasonMapping;
import com.venuenexus.session.domain.InvalidSessionTransitionException;
import com.venuenexus.session.domain.SessionTransitions;
import com.venuenexus.session.repository.CustomerSessionRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.persistence.OptimisticLockException;
import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Sole authoritative writer of {@code customer_session.state}.
 *
 * <p>Every state transition executes through {@link #applyAndRecordTransition}, which validates the
 * transition against {@link SessionTransitions}, persists the row, appends audit and outbox entries
 * in the same database transaction, and increments {@code session_state_total{state}}.
 */
@Service
public class SessionServiceImpl implements SessionService {

    private static final String AGGREGATE_TYPE = "customer_session";
    private static final String METRIC_SESSION_STATE_TOTAL = "session_state_total";

    private final CustomerSessionRepository repository;
    private final AuditPort auditPort;
    private final OutboxPort outboxPort;
    private final ResourcePort resourcePort;
    private final CartPort cartPort;
    private final SessionBillPort sessionBillPort;
    private final StaffAccessPolicy staffAccessPolicy;
    private final SessionCredentialIssuer credentialIssuer;
    private final SessionRevocationRegistry revocationRegistry;
    private final SessionProperties properties;
    private final MeterRegistry meterRegistry;
    private final Clock clock;

    public SessionServiceImpl(
            CustomerSessionRepository repository,
            AuditPort auditPort,
            OutboxPort outboxPort,
            ResourcePort resourcePort,
            CartPort cartPort,
            SessionBillPort sessionBillPort,
            StaffAccessPolicy staffAccessPolicy,
            SessionCredentialIssuer credentialIssuer,
            SessionRevocationRegistry revocationRegistry,
            SessionProperties properties,
            MeterRegistry meterRegistry,
            Clock clock
    ) {
        this.repository = repository;
        this.auditPort = auditPort;
        this.outboxPort = outboxPort;
        this.resourcePort = resourcePort;
        this.cartPort = cartPort;
        this.sessionBillPort = sessionBillPort;
        this.staffAccessPolicy = staffAccessPolicy;
        this.credentialIssuer = credentialIssuer;
        this.revocationRegistry = revocationRegistry;
        this.properties = properties;
        this.meterRegistry = meterRegistry;
        this.clock = clock;
    }

    @Override
    @Transactional
    public PendingSession createPending(CreatePendingCommand cmd) {
        Objects.requireNonNull(cmd, "cmd must not be null");
        Instant now = Instant.now(clock);
        Instant expiresAt = now.plus(properties.getAbsoluteTimeoutHours(), ChronoUnit.HOURS);

        CustomerSession session = CustomerSession.newPending(
                UUID.randomUUID(),
                cmd.tenantId(),
                cmd.venueId(),
                cmd.resourceId(),
                cmd.qrCredentialId(),
                cmd.otpChallengeId(),
                cmd.mobileHash(),
                cmd.maskedMobile(),
                now,
                expiresAt
        );

        CustomerSession saved = applyAndRecordTransition(
                session,
                SessionState.PENDING_STAFF_CONFIRMATION,
                null,
                null,
                "SESSION_PENDING",
                "session.pending",
                Map.of(),
                now
        );

        String credential = credentialIssuer.issue(
                saved.getId(),
                saved.getTenantId(),
                saved.getResourceId(),
                saved.getExpiresAt()
        );
        return new PendingSession(saved.getId(), credential, saved.getExpiresAt());
    }

    @Override
    @Transactional
    public SessionView confirm(UUID tenantId, UUID sessionId, StaffActor actor) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(sessionId, "sessionId must not be null");
        Objects.requireNonNull(actor, "actor must not be null");

        CustomerSession session = loadTenantSession(tenantId, sessionId);
        staffAccessPolicy.assertCanActOnVenueSession(actor, session.getTenantId(), session.getVenueId());

        ResourcePort.ResourceInfo resource = resourcePort.find(tenantId, session.getResourceId())
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Resource not found"));
        if (resource.status() == ResourcePort.ResourceStatus.OUT_OF_SERVICE) {
            throw new ApiException(ErrorCode.RESOURCE_OUT_OF_SERVICE, "Resource is out of service");
        }

        Instant now = Instant.now(clock);
        CustomerSession saved = applyAndRecordTransition(
                session,
                SessionState.ACTIVE,
                null,
                actor.userId(),
                "SESSION_ACTIVATED",
                "session.activated",
                Map.of(),
                now
        );
        return saved.toView();
    }

    @Override
    @Transactional
    public SessionView reject(UUID tenantId, UUID sessionId, StaffActor actor, RejectReason reason) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(sessionId, "sessionId must not be null");
        Objects.requireNonNull(actor, "actor must not be null");

        CustomerSession session = loadTenantSession(tenantId, sessionId);
        staffAccessPolicy.assertCanActOnVenueSession(actor, session.getTenantId(), session.getVenueId());

        RejectReason effectiveReason = reason != null ? reason : RejectReason.OTHER;
        Instant now = Instant.now(clock);
        CustomerSession saved = applyAndRecordTransition(
                session,
                SessionState.CLOSED,
                EndReason.REJECTED,
                actor.userId(),
                "SESSION_REJECTED",
                "session.ended",
                Map.of("rejectReason", effectiveReason.name()),
                now
        );
        revokeCredential(saved.getId(), saved.getExpiresAt());
        return saved.toView();
    }

    @Override
    @Transactional
    public SessionView endManual(UUID tenantId, UUID sessionId) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(sessionId, "sessionId must not be null");

        CustomerSession session = loadTenantSession(tenantId, sessionId);
        if (session.getState() == SessionState.CLOSED) {
            return session.toView();
        }

        Instant now = Instant.now(clock);
        CustomerSession saved = applyAndRecordTransition(
                session,
                SessionState.CLOSED,
                EndReason.MANUAL,
                null,
                "SESSION_ENDED",
                "session.ended",
                Map.of(),
                now
        );
        cartPort.clear(saved.getTenantId(), saved.getId());
        revokeCredential(saved.getId(), saved.getExpiresAt());
        return saved.toView();
    }

    @Override
    @Transactional
    public SessionView endAfterPayment(UUID tenantId, UUID sessionId) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(sessionId, "sessionId must not be null");

        CustomerSession session = loadTenantSession(tenantId, sessionId);
        SessionTransitions.assertAllowed(session.getState(), SessionState.CLOSED, EndReason.PAID);

        long outstanding = sessionBillPort.outstanding(sessionId);
        if (outstanding != 0L) {
            throw new InvalidSessionTransitionException("Cannot close session while bill balance is unpaid");
        }

        Instant now = Instant.now(clock);
        CustomerSession saved = applyAndRecordTransition(
                session,
                SessionState.CLOSED,
                EndReason.PAID,
                null,
                "SESSION_ENDED",
                "session.ended",
                Map.of(),
                now
        );
        cartPort.clear(saved.getTenantId(), saved.getId());
        revokeCredential(saved.getId(), saved.getExpiresAt());
        return saved.toView();
    }

    @Override
    @Transactional
    public int revokeByQrCredential(UUID tenantId, UUID qrCredentialId) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(qrCredentialId, "qrCredentialId must not be null");

        List<CustomerSession> openSessions = repository.findByTenantIdAndQrCredentialIdAndStateIn(
                tenantId,
                qrCredentialId,
                List.of(SessionState.PENDING_STAFF_CONFIRMATION, SessionState.ACTIVE)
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
                List.of(SessionState.PENDING_STAFF_CONFIRMATION, SessionState.ACTIVE)
        );
        return revokeOpenSessions(openSessions, "RESOURCE_REVOKED");
    }

    private int revokeOpenSessions(List<CustomerSession> openSessions, String trigger) {
        Instant now = Instant.now(clock);
        int closedCount = 0;
        for (CustomerSession session : openSessions) {
            CustomerSession saved = applyAndRecordTransition(
                    session,
                    SessionState.CLOSED,
                    EndReasonMapping.forResourceRevocation(),
                    null,
                    "SESSION_REVOKED",
                    "session.ended",
                    Map.of("trigger", trigger),
                    now
            );
            cartPort.clear(saved.getTenantId(), saved.getId());
            revokeCredential(saved.getId(), saved.getExpiresAt());
            closedCount++;
        }
        return closedCount;
    }

    @Transactional(readOnly = true)
    public PendingSessionPage listPending(StaffActor actor, int page, int size) {
        Objects.requireNonNull(actor, "actor must not be null");
        if (actor.roles().contains("PLATFORM_ADMIN")) {
            throw new ApiException(ErrorCode.FORBIDDEN, "Platform admins cannot access venue sessions");
        }
        int safePage = Math.max(0, page);
        int cappedSize = Math.min(Math.max(1, size), 100);
        PageRequest pageable = PageRequest.of(safePage, cappedSize);

        Page<CustomerSession> result;
        if (actor.roles().contains("TENANT_ADMIN")) {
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
                            session.getCreatedAt(),
                            session.getMobileMasked()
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
        Instant cutoff = Instant.now(clock)
                .minus(properties.getPendingConfirmationTimeoutMinutes(), ChronoUnit.MINUTES);
        List<CustomerSessionRepository.SessionKeyProjection> candidates =
                repository.findExpiredPendingKeys(cutoff, Math.max(1, batchSize));
        int closedCount = 0;
        for (CustomerSessionRepository.SessionKeyProjection key : candidates) {
            try {
                revokePendingSingle(key.getTenantId(), key.getId());
                closedCount++;
            } catch (InvalidSessionTransitionException ignored) {
                // Already handled concurrently by staff or another instance.
            }
        }
        return closedCount;
    }

    @Transactional
    public int expireIdleAndAbsoluteBatch(int batchSize) {
        Instant now = Instant.now(clock);
        Instant idleCutoff = now.minus(properties.getIdleTimeoutMinutes(), ChronoUnit.MINUTES);
        List<CustomerSessionRepository.SessionKeyProjection> candidates =
                repository.findExpiredActiveKeys(idleCutoff, now, Math.max(1, batchSize));
        int closedCount = 0;
        for (CustomerSessionRepository.SessionKeyProjection key : candidates) {
            try {
                expireActiveSingle(key.getTenantId(), key.getId(), now);
                closedCount++;
            } catch (InvalidSessionTransitionException ignored) {
                // Already closed concurrently by customer, staff, or another instance.
            }
        }
        return closedCount;
    }

    private void expireActiveSingle(UUID tenantId, UUID sessionId, Instant now) {
        CustomerSession session = loadTenantSession(tenantId, sessionId);
        if (session.getState() != SessionState.ACTIVE) {
            return;
        }
        boolean absoluteExpired = now.isAfter(session.getExpiresAt());
        EndReason reason = absoluteExpired
                ? EndReasonMapping.forAbsoluteExpiry()
                : EndReasonMapping.forIdleTimeout();
        String trigger = absoluteExpired ? "ABSOLUTE_EXPIRY" : "IDLE_TIMEOUT";

        CustomerSession saved = applyAndRecordTransition(
                session,
                SessionState.CLOSED,
                reason,
                null,
                "SESSION_EXPIRED",
                "session.ended",
                Map.of("trigger", trigger),
                now
        );
        cartPort.clear(saved.getTenantId(), saved.getId());
        revokeCredential(saved.getId(), saved.getExpiresAt());
    }

    private void revokePendingSingle(UUID tenantId, UUID sessionId) {
        CustomerSession session = loadTenantSession(tenantId, sessionId);
        if (session.getState() != SessionState.PENDING_STAFF_CONFIRMATION) {
            return;
        }
        Instant now = Instant.now(clock);
        CustomerSession saved = applyAndRecordTransition(
                session,
                SessionState.CLOSED,
                EndReasonMapping.forPendingConfirmationTimeout(),
                null,
                "SESSION_PENDING_TIMEOUT",
                "session.ended",
                Map.of("trigger", "PENDING_CONFIRMATION_TIMEOUT"),
                now
        );
        cartPort.clear(saved.getTenantId(), saved.getId());
        revokeCredential(saved.getId(), saved.getExpiresAt());
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<SessionView> findSession(UUID tenantId, UUID sessionId) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(sessionId, "sessionId must not be null");
        return repository.findByTenantIdAndId(tenantId, sessionId).map(CustomerSession::toView);
    }

    /**
     * Phase 4 integration helper (for {@code ActiveSessionValidator}): verifies session exists in
     * {@code tenantId}, is {@code ACTIVE}, and has not exceeded idle or absolute expiry.
     */
    @Transactional(readOnly = true)
    public SessionView requireActiveSession(UUID tenantId, UUID sessionId) {
        CustomerSession session = loadTenantSession(tenantId, sessionId);
        if (session.getState() != SessionState.ACTIVE) {
            throw new ApiException(ErrorCode.SESSION_NOT_ACTIVE, "Customer session is not active");
        }
        Instant now = Instant.now(clock);
        Instant idleDeadline = session.getLastActivityAt()
                .plus(properties.getIdleTimeoutMinutes(), ChronoUnit.MINUTES);
        if (now.isAfter(idleDeadline) || now.isAfter(session.getExpiresAt())) {
            throw new ApiException(ErrorCode.SESSION_EXPIRED, "Customer session has expired");
        }
        return session.toView();
    }

    /**
     * Phase 4 integration helper (for {@code ActiveSessionValidator}): verifies session ownership within {@code tenantId}.
     */
    @Transactional(readOnly = true)
    public SessionView requireOwnedSession(UUID tenantId, UUID sessionId) {
        return loadTenantSession(tenantId, sessionId).toView();
    }

    @Transactional
    public SessionView expireIdle(UUID tenantId, UUID sessionId) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(sessionId, "sessionId must not be null");

        CustomerSession session = loadTenantSession(tenantId, sessionId);
        if (session.getState() == SessionState.CLOSED) {
            return session.toView();
        }

        Instant now = Instant.now(clock);
        CustomerSession saved = applyAndRecordTransition(
                session,
                SessionState.CLOSED,
                EndReasonMapping.forIdleTimeout(),
                null,
                "SESSION_EXPIRED",
                "session.ended",
                Map.of("trigger", "IDLE_TIMEOUT"),
                now
        );
        cartPort.clear(saved.getTenantId(), saved.getId());
        revokeCredential(saved.getId(), saved.getExpiresAt());
        return saved.toView();
    }

    @Transactional
    public void touchActivity(UUID tenantId, UUID sessionId, Instant activityTime) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(sessionId, "sessionId must not be null");
        Objects.requireNonNull(activityTime, "activityTime must not be null");

        repository.findByTenantIdAndId(tenantId, sessionId).ifPresent(session -> {
            if (session.getState() == SessionState.ACTIVE) {
                session.touchActivity(activityTime);
                repository.save(session);
            }
        });
    }

    private CustomerSession loadTenantSession(UUID tenantId, UUID sessionId) {
        return repository.findByTenantIdAndId(tenantId, sessionId)
                .orElseThrow(() -> new ApiException(ErrorCode.SESSION_NOT_FOUND, "Session not found"));
    }

    /**
     * Single transition funnel for all {@code customer_session.state} mutations.
     */
    private CustomerSession applyAndRecordTransition(
            CustomerSession session,
            SessionState targetState,
            EndReason endReason,
            UUID actorId,
            String auditEventType,
            String outboxEventType,
            Map<String, Object> extraDetails,
            Instant now
    ) {
        session.applyTransition(targetState, endReason, actorId, now);

        CustomerSession saved;
        try {
            saved = repository.saveAndFlush(session);
        } catch (ObjectOptimisticLockingFailureException | OptimisticLockException ex) {
            throw new InvalidSessionTransitionException("Already handled", ex);
        } catch (DataIntegrityViolationException ex) {
            if (targetState == SessionState.PENDING_STAFF_CONFIRMATION) {
                throw new ApiException(
                        ErrorCode.ACTIVE_SESSION_EXISTS,
                        "An active or pending session already exists for this mobile number at this venue",
                        ex
                );
            }
            throw ex;
        }

        String traceId = MDC.get(TraceIdFilter.MDC_TRACE_ID);
        Map<String, Object> details = buildSafePayload(saved, endReason, extraDetails);

        auditPort.record(new AuditPort.AuditEntry(
                saved.getTenantId(),
                actorId,
                auditEventType,
                "SUCCESS",
                traceId,
                details
        ));

        outboxPort.append(new OutboxPort.OutboxEntry(
                saved.getTenantId(),
                saved.getVenueId(),
                outboxEventType,
                AGGREGATE_TYPE,
                saved.getId().toString(),
                traceId,
                actorId != null ? "STAFF" : "SYSTEM",
                actorId != null ? actorId.toString() : null,
                details
        ));

        incrementStateMetric(targetState);
        return saved;
    }

    private Map<String, Object> buildSafePayload(
            CustomerSession session,
            EndReason endReason,
            Map<String, Object> extraDetails
    ) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("sessionId", session.getId().toString());
        details.put("tenantId", session.getTenantId().toString());
        details.put("venueId", session.getVenueId().toString());
        details.put("resourceId", session.getResourceId().toString());
        details.put("mobileMasked", session.getMobileMasked());
        details.put("state", session.getState().name());
        if (endReason != null) {
            details.put("endReason", endReason.name());
        }
        if (extraDetails != null && !extraDetails.isEmpty()) {
            details.putAll(extraDetails);
        }
        return Map.copyOf(details);
    }

    private void incrementStateMetric(SessionState targetState) {
        Runnable increment = () -> Counter.builder(METRIC_SESSION_STATE_TOTAL)
                .tag("state", targetState.name())
                .register(meterRegistry)
                .increment();

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    increment.run();
                }
            });
        } else {
            increment.run();
        }
    }

    private void revokeCredential(UUID sessionId, Instant expiresAt) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    revocationRegistry.revoke(sessionId, expiresAt);
                }
            });
        } else {
            revocationRegistry.revoke(sessionId, expiresAt);
        }
    }
}
