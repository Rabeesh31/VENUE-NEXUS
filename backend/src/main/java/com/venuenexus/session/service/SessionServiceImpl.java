package com.venuenexus.session.service;

import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.common.filter.TraceIdFilter;
import com.venuenexus.identity.repository.AppUserRepository;
import com.venuenexus.port.AuditPort;
import com.venuenexus.port.CartPort;
import com.venuenexus.port.OutboxPort;
import com.venuenexus.port.ResourcePort;
import com.venuenexus.port.SessionBillPort;
import com.venuenexus.security.StaffAccessPolicy;
import com.venuenexus.session.api.CreatePendingCommand;
import com.venuenexus.session.api.CustomerSessionDetails;
import com.venuenexus.session.api.PendingSession;
import com.venuenexus.session.api.PendingActivationView;
import com.venuenexus.session.api.RejectReason;
import com.venuenexus.session.api.SessionView;
import com.venuenexus.session.api.StaffActor;
import com.venuenexus.session.config.SessionProperties;
import com.venuenexus.session.entity.CustomerSession;
import com.venuenexus.session.entity.SessionEndReason;
import com.venuenexus.session.entity.SessionState;
import com.venuenexus.session.repository.CustomerSessionRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.persistence.OptimisticLockException;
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
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Sole authoritative writer of {@code customer_session.state}, adapted to Phase 2's seven-state
 * persistence model ({@link SessionState} and {@link SessionEndReason}).
 */
@Service
public class SessionServiceImpl implements SessionService {

    private static final String AGGREGATE_TYPE = "customer_session";
    private static final String METRIC_SESSION_STATE_TOTAL = "session_state_total";
    private static final List<SessionState> NON_TERMINAL_STATES = List.of(
            SessionState.PENDING_OTP,
            SessionState.PENDING_STAFF_CONFIRMATION,
            SessionState.ACTIVE
    );

    private final CustomerSessionRepository repository;
    private final AuditPort auditPort;
    private final OutboxPort outboxPort;
    private final ResourcePort resourcePort;
    private final CartPort cartPort;
    private final SessionBillPort sessionBillPort;
    private final StaffAccessPolicy staffAccessPolicy;
    private final SessionCredentialIssuer credentialIssuer;
    private final SessionRevocationRegistry revocationRegistry;
    private final AppUserRepository appUserRepository;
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
            AppUserRepository appUserRepository,
            SessionProperties properties,
            ObjectProvider<MeterRegistry> meterRegistryProvider,
            Clock clock
    ) {
        this.repository = Objects.requireNonNull(repository);
        this.auditPort = Objects.requireNonNull(auditPort);
        this.outboxPort = Objects.requireNonNull(outboxPort);
        this.resourcePort = Objects.requireNonNull(resourcePort);
        this.cartPort = Objects.requireNonNull(cartPort);
        this.sessionBillPort = Objects.requireNonNull(sessionBillPort);
        this.staffAccessPolicy = Objects.requireNonNull(staffAccessPolicy);
        this.credentialIssuer = Objects.requireNonNull(credentialIssuer);
        this.revocationRegistry = Objects.requireNonNull(revocationRegistry);
        this.appUserRepository = Objects.requireNonNull(appUserRepository);
        this.properties = Objects.requireNonNull(properties);
        this.meterRegistry = meterRegistryProvider.getIfAvailable();
        this.clock = Objects.requireNonNull(clock);
    }

    @Override
    @Transactional(noRollbackFor = ApiException.class)
    public PendingSession createPending(CreatePendingCommand cmd) {
        Objects.requireNonNull(cmd, "cmd must not be null");
        if (repository.findActiveOrPendingByTenantIdAndVenueIdAndMobileHash(
                cmd.tenantId(), cmd.venueId(), cmd.mobileHash()).isPresent()) {
            throw new ApiException(
                    ErrorCode.ACTIVE_SESSION_EXISTS,
                    "An active or pending session already exists for this mobile number at this venue");
        }
        OffsetDateTime now = OffsetDateTime.ofInstant(Instant.now(clock), ZoneOffset.UTC);
        OffsetDateTime expiresAt = now.plusHours(properties.getAbsoluteTimeoutHours());

        SessionTransitions.assertAllowed(null, SessionState.PENDING_STAFF_CONFIRMATION, null);

        CustomerSession session = CustomerSession.builder()
                .tenantId(cmd.tenantId())
                .venueId(cmd.venueId())
                .resourceId(cmd.resourceId())
                .qrCredentialId(cmd.qrCredentialId())
                .otpChallengeId(cmd.otpChallengeId())
                .mobileHash(cmd.mobileHash())
                .mobileEnc(cmd.mobileEnc())
                .mobileMasked(cmd.maskedMobile())
                .state(SessionState.PENDING_STAFF_CONFIRMATION)
                .lastActivityAt(now)
                .expiresAt(expiresAt)
                .build();

        CustomerSession saved = applyAndRecordTransition(
                session,
                SessionState.PENDING_STAFF_CONFIRMATION,
                null,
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
                saved.getExpiresAt().toInstant()
        );
        return new PendingSession(saved.getId(), credential, saved.getExpiresAt().toInstant());
    }

    @Override
    @Transactional
    public SessionView confirm(UUID tenantId, UUID sessionId, StaffActor actor) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(sessionId, "sessionId must not be null");
        Objects.requireNonNull(actor, "actor must not be null");

        CustomerSession session = loadTenantSession(tenantId, sessionId);
        staffAccessPolicy.assertCanActOnVenueSession(
                actor.tenantId(), actor.venueIds(), actor.roles(), session.getTenantId(), session.getVenueId());

        ResourcePort.ResourceInfo resource = resourcePort.find(tenantId, session.getResourceId())
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Resource not found"));
        if (resource.status() == ResourcePort.ResourceStatus.OUT_OF_SERVICE) {
            throw new ApiException(ErrorCode.RESOURCE_OUT_OF_SERVICE, "Resource is out of service");
        }

        OffsetDateTime now = OffsetDateTime.ofInstant(Instant.now(clock), ZoneOffset.UTC);
        UUID persistedConfirmedBy = resolvePersistedAppUserId(actor.userId());
        CustomerSession saved = applyAndRecordTransition(
                session,
                SessionState.ACTIVE,
                null,
                persistedConfirmedBy,
                actor.userId(),
                "SESSION_ACTIVATED",
                "session.activated",
                Map.of(),
                now
        );
        return toView(saved);
    }

    @Override
    @Transactional
    public SessionView reject(UUID tenantId, UUID sessionId, StaffActor actor, RejectReason reason) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(sessionId, "sessionId must not be null");
        Objects.requireNonNull(actor, "actor must not be null");

        CustomerSession session = loadTenantSession(tenantId, sessionId);
        staffAccessPolicy.assertCanActOnVenueSession(
                actor.tenantId(), actor.venueIds(), actor.roles(), session.getTenantId(), session.getVenueId());

        RejectReason effectiveReason = reason != null ? reason : RejectReason.OTHER;
        OffsetDateTime now = OffsetDateTime.ofInstant(Instant.now(clock), ZoneOffset.UTC);
        UUID persistedConfirmedBy = resolvePersistedAppUserId(actor.userId());
        CustomerSession saved = applyAndRecordTransition(
                session,
                SessionState.REVOKED,
                SessionEndReason.REJECTED,
                persistedConfirmedBy,
                actor.userId(),
                "SESSION_REJECTED",
                "session.ended",
                Map.of("rejectReason", effectiveReason.name()),
                now
        );
        revokeCredential(saved.getId(), saved.getExpiresAt().toInstant());
        return toView(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PendingActivationView> listPendingActivations(UUID tenantId, UUID venueId, StaffActor actor) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(venueId, "venueId must not be null");
        Objects.requireNonNull(actor, "actor must not be null");
        staffAccessPolicy.assertCanActOnVenueSession(
                actor.tenantId(), actor.venueIds(), actor.roles(), tenantId, venueId);

        Instant now = Instant.now(clock);
        return repository.findByTenantIdAndVenueIdAndStateOrderByCreatedAtAsc(
                        tenantId, venueId, SessionState.PENDING_STAFF_CONFIRMATION)
                .stream()
                .map(session -> {
                    ResourcePort.ResourceInfo resource = resourcePort.find(tenantId, session.getResourceId())
                            .filter(info -> Objects.equals(info.venueId(), venueId))
                            .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Resource not found"));
                    String status = session.getExpiresAt().toInstant().isAfter(now) ? "REQUESTED" : "EXPIRED";
                    return new PendingActivationView(
                            session.getId(),
                            session.getVenueId(),
                            session.getResourceId(),
                            resource.name(),
                            session.getCreatedAt().toInstant(),
                            session.getMobileMasked(),
                            status,
                            session.getVersion());
                })
                .toList();
    }

    @Override
    @Transactional
    public SessionView endManual(UUID tenantId, UUID sessionId) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(sessionId, "sessionId must not be null");

        CustomerSession session = loadTenantSession(tenantId, sessionId);
        if (session.getState() == SessionState.ENDED_MANUAL) {
            return toView(session);
        }

        OffsetDateTime now = OffsetDateTime.ofInstant(Instant.now(clock), ZoneOffset.UTC);
        CustomerSession saved = applyAndRecordTransition(
                session,
                SessionState.ENDED_MANUAL,
                SessionEndReason.MANUAL,
                null,
                null,
                "SESSION_ENDED",
                "session.ended",
                Map.of(),
                now
        );
        cartPort.clear(saved.getTenantId(), saved.getId());
        revokeCredential(saved.getId(), saved.getExpiresAt().toInstant());
        return toView(saved);
    }

    @Override
    @Transactional
    public SessionView endAfterPayment(UUID tenantId, UUID sessionId) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(sessionId, "sessionId must not be null");

        CustomerSession session = loadTenantSession(tenantId, sessionId);
        SessionTransitions.assertAllowed(session.getState(), SessionState.ENDED_PAID, SessionEndReason.PAID);

        long outstanding = sessionBillPort.outstanding(tenantId, sessionId);
        if (outstanding != 0L) {
            throw new InvalidSessionTransitionException("Cannot end session while bill balance is unpaid");
        }

        OffsetDateTime now = OffsetDateTime.ofInstant(Instant.now(clock), ZoneOffset.UTC);
        CustomerSession saved = applyAndRecordTransition(
                session,
                SessionState.ENDED_PAID,
                SessionEndReason.PAID,
                null,
                null,
                "SESSION_ENDED",
                "session.ended",
                Map.of(),
                now
        );
        cartPort.clear(saved.getTenantId(), saved.getId());
        revokeCredential(saved.getId(), saved.getExpiresAt().toInstant());
        return toView(saved);
    }

    @Override
    @Transactional
    public int revokeByQrCredential(UUID tenantId, UUID qrCredentialId) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(qrCredentialId, "qrCredentialId must not be null");

        List<CustomerSession> openSessions = repository.findByTenantIdAndQrCredentialIdAndStateIn(
                tenantId, qrCredentialId, NON_TERMINAL_STATES);
        return revokeSessions(openSessions, Map.of(
                "trigger", "QR_REVOKED",
                "qrCredentialId", qrCredentialId.toString()
        ));
    }

    @Override
    @Transactional
    public int revokeByResource(UUID tenantId, UUID resourceId) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(resourceId, "resourceId must not be null");

        List<CustomerSession> openSessions = repository.findByTenantIdAndResourceIdAndStateIn(
                tenantId, resourceId, NON_TERMINAL_STATES);
        return revokeSessions(openSessions, Map.of("trigger", "RESOURCE_REVOKED"));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<SessionView> findSession(UUID tenantId, UUID sessionId) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(sessionId, "sessionId must not be null");
        return repository.findByTenantIdAndId(tenantId, sessionId).map(SessionServiceImpl::toView);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CustomerSessionDetails> findCustomerSession(UUID tenantId, UUID sessionId) {
        return findSession(tenantId, sessionId).map(session -> {
            var resource = resourcePort.find(tenantId, session.resourceId()).orElse(null);
            long idleSeconds = session.expiresAt() == null
                    ? 0
                    : java.time.Duration.between(Instant.now(clock), session.expiresAt()).getSeconds();
            return new CustomerSessionDetails(
                    session.sessionId(),
                    session.venueId(),
                    resource == null ? "" : resource.venueName(),
                    session.resourceId(),
                    resource == null ? "" : resource.name(),
                    session.state().name(),
                    Math.max(0, idleSeconds));
        });
    }

    @Transactional
    public SessionView expireIdle(UUID tenantId, UUID sessionId) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(sessionId, "sessionId must not be null");

        CustomerSession session = loadTenantSession(tenantId, sessionId);
        if (session.getState() == SessionState.EXPIRED) {
            return toView(session);
        }

        OffsetDateTime now = OffsetDateTime.ofInstant(Instant.now(clock), ZoneOffset.UTC);
        CustomerSession saved = applyAndRecordTransition(
                session,
                SessionState.EXPIRED,
                SessionEndReason.IDLE,
                null,
                null,
                "SESSION_EXPIRED",
                "session.ended",
                Map.of("trigger", "IDLE_TIMEOUT"),
                now
        );
        cartPort.clear(saved.getTenantId(), saved.getId());
        revokeCredential(saved.getId(), saved.getExpiresAt().toInstant());
        return toView(saved);
    }

    @Transactional
    public void touchActivity(UUID tenantId, UUID sessionId, Instant activityTime) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(sessionId, "sessionId must not be null");
        Objects.requireNonNull(activityTime, "activityTime must not be null");

        repository.findByTenantIdAndId(tenantId, sessionId).ifPresent(session -> {
            if (session.getState() == SessionState.ACTIVE) {
                session.touchActivity(OffsetDateTime.ofInstant(activityTime, ZoneOffset.UTC));
                repository.save(session);
            }
        });
    }

    private int revokeSessions(List<CustomerSession> openSessions, Map<String, Object> details) {
        OffsetDateTime now = OffsetDateTime.ofInstant(Instant.now(clock), ZoneOffset.UTC);
        int revokedCount = 0;
        for (CustomerSession session : openSessions) {
            CustomerSession saved = applyAndRecordTransition(
                    session,
                    SessionState.REVOKED,
                    SessionEndReason.REVOKED,
                    null,
                    null,
                    "SESSION_REVOKED",
                    "session.ended",
                    details,
                    now
            );
            cartPort.clear(saved.getTenantId(), saved.getId());
            revokeCredential(saved.getId(), saved.getExpiresAt().toInstant());
            revokedCount++;
        }
        return revokedCount;
    }

    private CustomerSession loadTenantSession(UUID tenantId, UUID sessionId) {
        return repository.findByTenantIdAndId(tenantId, sessionId)
                .orElseThrow(() -> new ApiException(ErrorCode.SESSION_NOT_FOUND, "Session not found"));
    }

    private UUID resolvePersistedAppUserId(UUID actorUserId) {
        if (actorUserId != null && appUserRepository.existsById(actorUserId)) {
            return actorUserId;
        }
        return null;
    }

    private CustomerSession applyAndRecordTransition(
            CustomerSession session,
            SessionState targetState,
            SessionEndReason endReason,
            UUID persistedActorId,
            UUID auditActorId,
            String auditEventType,
            String outboxEventType,
            Map<String, Object> extraDetails,
            OffsetDateTime now
    ) {
        if (session.getId() != null) {
            SessionTransitions.assertAllowed(session.getState(), targetState, endReason);
            session.applyTransition(targetState, endReason, persistedActorId, now);
        }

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
                        ex);
            }
            throw ex;
        }

        String traceId = TraceIdFilter.getCurrentTraceId();
        Map<String, Object> details = buildSafePayload(saved, endReason, auditActorId, extraDetails);

        auditPort.record(new AuditPort.AuditEntry(
                saved.getTenantId(),
                auditActorId,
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
                auditActorId != null ? "STAFF" : "SYSTEM",
                auditActorId != null ? auditActorId.toString() : null,
                details
        ));

        incrementStateMetric(targetState);
        return saved;
    }

    private Map<String, Object> buildSafePayload(
            CustomerSession session,
            SessionEndReason endReason,
            UUID actorId,
            Map<String, Object> extraDetails
    ) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("sessionId", session.getId().toString());
        details.put("tenantId", session.getTenantId().toString());
        details.put("venueId", session.getVenueId().toString());
        details.put("resourceId", session.getResourceId().toString());
        if (session.getQrCredentialId() != null) {
            details.put("qrCredentialId", session.getQrCredentialId().toString());
        }
        if (session.getMobileMasked() != null) {
            details.put("mobileMasked", session.getMobileMasked());
        }
        details.put("state", session.getState().name());
        if (endReason != null) {
            details.put("endReason", endReason.name());
        }
        if (actorId != null) {
            details.put("actorId", actorId.toString());
        }
        if (extraDetails != null && !extraDetails.isEmpty()) {
            details.putAll(extraDetails);
        }
        return Map.copyOf(details);
    }

    private void incrementStateMetric(SessionState targetState) {
        if (meterRegistry == null) {
            return;
        }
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

    public static SessionView toView(CustomerSession session) {
        return new SessionView(
                session.getId(),
                session.getTenantId(),
                session.getVenueId(),
                session.getResourceId(),
                session.getQrCredentialId(),
                session.getOtpChallengeId(),
                session.getMobileMasked(),
                session.getState(),
                session.getConfirmedBy(),
                session.getActivatedAt() != null ? session.getActivatedAt().toInstant() : null,
                session.getLastActivityAt() != null ? session.getLastActivityAt().toInstant() : null,
                session.getExpiresAt() != null ? session.getExpiresAt().toInstant() : null,
                session.getEndedAt() != null ? session.getEndedAt().toInstant() : null,
                session.getEndReason(),
                session.getVersion(),
                session.getCreatedAt() != null ? session.getCreatedAt().toInstant() : null
        );
    }
}
