package com.venuenexus.session.service;

import com.venuenexus.common.ApiException;
import com.venuenexus.common.ErrorCode;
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
import com.venuenexus.session.api.SessionState;
import com.venuenexus.session.api.SessionView;
import com.venuenexus.session.api.StaffActor;
import com.venuenexus.session.config.SessionProperties;
import com.venuenexus.session.domain.CustomerSession;
import com.venuenexus.session.domain.InvalidSessionTransitionException;
import com.venuenexus.session.repository.CustomerSessionRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SessionServiceImplTest {

    private static final UUID TENANT_A = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID TENANT_B = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID VENUE_A1 = UUID.fromString("aaaa1111-1111-1111-1111-111111111111");
    private static final UUID VENUE_A2 = UUID.fromString("aaaa2222-2222-2222-2222-222222222222");
    private static final UUID RESOURCE_1 = UUID.fromString("cccc1111-1111-1111-1111-111111111111");
    private static final String MOBILE_HASH = "f".repeat(64);
    private static final String MASKED_MOBILE = "+91 ****** 3210";
    private static final Instant NOW = Instant.parse("2026-12-08T10:00:00Z");

    @Mock
    private CustomerSessionRepository repository;
    @Mock
    private AuditPort auditPort;
    @Mock
    private OutboxPort outboxPort;
    @Mock
    private ResourcePort resourcePort;
    @Mock
    private CartPort cartPort;
    @Mock
    private SessionBillPort sessionBillPort;
    @Mock
    private SessionCredentialIssuer credentialIssuer;
    @Mock
    private SessionRevocationRegistry revocationRegistry;

    private SimpleMeterRegistry meterRegistry;
    private SessionServiceImpl service;

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();
        SessionProperties props = new SessionProperties();
        service = new SessionServiceImpl(
                repository,
                auditPort,
                outboxPort,
                resourcePort,
                cartPort,
                sessionBillPort,
                new StaffAccessPolicy(),
                credentialIssuer,
                revocationRegistry,
                props,
                meterRegistry,
                Clock.fixed(NOW, ZoneOffset.UTC)
        );
        lenient().when(repository.saveAndFlush(any(CustomerSession.class)))
                .thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void createPendingPersistsSessionRecordsSafeAuditOutboxAndIncrementsMetric() {
        when(credentialIssuer.issue(any(), eq(TENANT_A), eq(RESOURCE_1), any())).thenReturn("signed-cred");

        PendingSession result = service.createPending(
                new CreatePendingCommand(TENANT_A, VENUE_A1, RESOURCE_1, MOBILE_HASH, MASKED_MOBILE)
        );

        assertThat(result.sessionId()).isNotNull();
        assertThat(result.credential()).isEqualTo("signed-cred");
        assertThat(result.expiresAt()).isEqualTo(NOW.plusSeconds(6 * 3600L));

        ArgumentCaptor<AuditPort.AuditEntry> auditCaptor = ArgumentCaptor.forClass(AuditPort.AuditEntry.class);
        verify(auditPort).record(auditCaptor.capture());
        assertThat(auditCaptor.getValue().eventType()).isEqualTo("SESSION_PENDING");
        assertThat(auditCaptor.getValue().details().toString())
                .doesNotContain(MOBILE_HASH)
                .doesNotContain("signed-cred")
                .contains(MASKED_MOBILE);

        ArgumentCaptor<OutboxPort.OutboxEntry> outboxCaptor = ArgumentCaptor.forClass(OutboxPort.OutboxEntry.class);
        verify(outboxPort).append(outboxCaptor.capture());
        assertThat(outboxCaptor.getValue().eventType()).isEqualTo("session.pending");
        assertThat(outboxCaptor.getValue().payload().toString())
                .doesNotContain(MOBILE_HASH)
                .doesNotContain("signed-cred");

        assertThat(meterRegistry.get("session_state_total")
                .tag("state", "PENDING_STAFF_CONFIRMATION").counter().count()).isEqualTo(1.0);
    }

    @Test
    void createPendingTranslatesDuplicateActiveIndexViolationToActiveSessionExists() {
        when(repository.saveAndFlush(any(CustomerSession.class)))
                .thenThrow(new DataIntegrityViolationException("uq_active_session_per_number"));

        assertThatThrownBy(() -> service.createPending(
                new CreatePendingCommand(TENANT_A, VENUE_A1, RESOURCE_1, MOBILE_HASH, MASKED_MOBILE)
        ))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ACTIVE_SESSION_EXISTS);

        verify(auditPort, never()).record(any());
        verify(outboxPort, never()).append(any());
    }

    @Test
    void confirmTransitionsPendingSessionToActiveWhenResourceAvailable() {
        CustomerSession pending = pendingSession(TENANT_A, VENUE_A1);
        StaffActor waiter = new StaffActor(UUID.randomUUID(), TENANT_A, Set.of(VENUE_A1), Set.of("STAFF"));

        when(repository.findByTenantIdAndId(TENANT_A, pending.getId())).thenReturn(Optional.of(pending));
        when(resourcePort.find(TENANT_A, RESOURCE_1))
                .thenReturn(Optional.of(new ResourcePort.ResourceInfo(RESOURCE_1, TENANT_A, VENUE_A1, "Table 7", ResourcePort.ResourceStatus.AVAILABLE)));

        SessionView view = service.confirm(TENANT_A, pending.getId(), waiter);

        assertThat(view.state()).isEqualTo(SessionState.ACTIVE);
        assertThat(view.confirmedBy()).isEqualTo(waiter.userId());
        assertThat(view.activatedAt()).isEqualTo(NOW);

        verify(outboxPort).append(any());
        assertThat(meterRegistry.get("session_state_total").tag("state", "ACTIVE").counter().count()).isEqualTo(1.0);
    }

    @Test
    void confirmRejectsOutOfServiceResourceWith409() {
        CustomerSession pending = pendingSession(TENANT_A, VENUE_A1);
        StaffActor waiter = new StaffActor(UUID.randomUUID(), TENANT_A, Set.of(VENUE_A1), Set.of("STAFF"));

        when(repository.findByTenantIdAndId(TENANT_A, pending.getId())).thenReturn(Optional.of(pending));
        when(resourcePort.find(TENANT_A, RESOURCE_1))
                .thenReturn(Optional.of(new ResourcePort.ResourceInfo(RESOURCE_1, TENANT_A, VENUE_A1, "Table 7", ResourcePort.ResourceStatus.OUT_OF_SERVICE)));

        assertThatThrownBy(() -> service.confirm(TENANT_A, pending.getId(), waiter))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.RESOURCE_OUT_OF_SERVICE);
    }

    @Test
    void tSes01_confirmClosedSessionReturnsInvalidTransition() {
        CustomerSession closed = pendingSession(TENANT_A, VENUE_A1);
        closed.applyTransition(SessionState.CLOSED, EndReason.MANUAL, null, NOW);
        StaffActor waiter = new StaffActor(UUID.randomUUID(), TENANT_A, Set.of(VENUE_A1), Set.of("STAFF"));

        when(repository.findByTenantIdAndId(TENANT_A, closed.getId())).thenReturn(Optional.of(closed));
        when(resourcePort.find(TENANT_A, RESOURCE_1))
                .thenReturn(Optional.of(new ResourcePort.ResourceInfo(RESOURCE_1, TENANT_A, VENUE_A1, "Table 7", ResourcePort.ResourceStatus.AVAILABLE)));

        assertThatThrownBy(() -> service.confirm(TENANT_A, closed.getId(), waiter))
                .isInstanceOf(InvalidSessionTransitionException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_TRANSITION);
    }

    @Test
    void confirmTranslatesOptimisticLockToInvalidTransitionAlreadyHandled() {
        CustomerSession pending = pendingSession(TENANT_A, VENUE_A1);
        StaffActor waiter = new StaffActor(UUID.randomUUID(), TENANT_A, Set.of(VENUE_A1), Set.of("STAFF"));

        when(repository.findByTenantIdAndId(TENANT_A, pending.getId())).thenReturn(Optional.of(pending));
        when(resourcePort.find(TENANT_A, RESOURCE_1))
                .thenReturn(Optional.of(new ResourcePort.ResourceInfo(RESOURCE_1, TENANT_A, VENUE_A1, "Table 7", ResourcePort.ResourceStatus.AVAILABLE)));
        when(repository.saveAndFlush(any())).thenThrow(new ObjectOptimisticLockingFailureException(CustomerSession.class, pending.getId()));

        assertThatThrownBy(() -> service.confirm(TENANT_A, pending.getId(), waiter))
                .isInstanceOf(InvalidSessionTransitionException.class)
                .hasMessage("Already handled");
    }

    @Test
    void confirmEnforcesTenantAndVenueScope() {
        CustomerSession pending = pendingSession(TENANT_A, VENUE_A1);
        StaffActor tenantBStaff = new StaffActor(UUID.randomUUID(), TENANT_B, Set.of(VENUE_A1), Set.of("STAFF"));
        StaffActor wrongVenueStaff = new StaffActor(UUID.randomUUID(), TENANT_A, Set.of(VENUE_A2), Set.of("STAFF"));
        StaffActor platformAdmin = new StaffActor(UUID.randomUUID(), TENANT_A, Set.of(), Set.of("PLATFORM_ADMIN"));

        when(repository.findByTenantIdAndId(TENANT_B, pending.getId())).thenReturn(Optional.empty());
        when(repository.findByTenantIdAndId(TENANT_A, pending.getId())).thenReturn(Optional.of(pending));

        assertThatThrownBy(() -> service.confirm(TENANT_B, pending.getId(), tenantBStaff))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.SESSION_NOT_FOUND);

        assertThatThrownBy(() -> service.confirm(TENANT_A, pending.getId(), wrongVenueStaff))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);

        assertThatThrownBy(() -> service.confirm(TENANT_A, pending.getId(), platformAdmin))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
    }

    @Test
    void rejectClosesSessionWithRejectedReasonAndRevokesCredential() {
        CustomerSession pending = pendingSession(TENANT_A, VENUE_A1);
        StaffActor manager = new StaffActor(UUID.randomUUID(), TENANT_A, Set.of(VENUE_A1), Set.of("VENUE_MANAGER"));
        when(repository.findByTenantIdAndId(TENANT_A, pending.getId())).thenReturn(Optional.of(pending));

        SessionView view = service.reject(TENANT_A, pending.getId(), manager, null);

        assertThat(view.state()).isEqualTo(SessionState.CLOSED);
        assertThat(view.endReason()).isEqualTo(EndReason.REJECTED);
        verify(revocationRegistry).revoke(pending.getId(), pending.getExpiresAt());

        ArgumentCaptor<OutboxPort.OutboxEntry> outboxCaptor = ArgumentCaptor.forClass(OutboxPort.OutboxEntry.class);
        verify(outboxPort).append(outboxCaptor.capture());
        assertThat(outboxCaptor.getValue().eventType()).isEqualTo("session.ended");
        assertThat(outboxCaptor.getValue().payload()).containsEntry("endReason", "REJECTED");
        assertThat(outboxCaptor.getValue().payload()).containsEntry("rejectReason", RejectReason.OTHER.name());
    }

    @Test
    void endManualIsIdempotentAndWritesAuditOutboxOnce() {
        CustomerSession active = activeSession(TENANT_A, VENUE_A1);
        when(repository.findByTenantIdAndId(TENANT_A, active.getId())).thenReturn(Optional.of(active));

        SessionView first = service.endManual(TENANT_A, active.getId());
        SessionView second = service.endManual(TENANT_A, active.getId());

        assertThat(first.state()).isEqualTo(SessionState.CLOSED);
        assertThat(first.endReason()).isEqualTo(EndReason.MANUAL);
        assertThat(second).isEqualTo(first);

        verify(cartPort, times(1)).clear(TENANT_A, active.getId());
        verify(revocationRegistry, times(1)).revoke(active.getId(), active.getExpiresAt());
        verify(auditPort, times(1)).record(any());
        verify(outboxPort, times(1)).append(any());
    }

    @Test
    void endAfterPaymentRequiresZeroOutstandingAndActiveSession() {
        CustomerSession active = activeSession(TENANT_A, VENUE_A1);
        when(repository.findByTenantIdAndId(TENANT_A, active.getId())).thenReturn(Optional.of(active));
        when(sessionBillPort.outstanding(active.getId())).thenReturn(25000L).thenReturn(0L);

        assertThatThrownBy(() -> service.endAfterPayment(TENANT_A, active.getId()))
                .isInstanceOf(InvalidSessionTransitionException.class);
        verify(auditPort, never()).record(any());

        SessionView closed = service.endAfterPayment(TENANT_A, active.getId());
        assertThat(closed.state()).isEqualTo(SessionState.CLOSED);
        assertThat(closed.endReason()).isEqualTo(EndReason.PAID);
        verify(revocationRegistry).revoke(active.getId(), active.getExpiresAt());
    }

    @Test
    void revokeByResourceClosesAllOpenSessionsForResource() {
        CustomerSession s1 = pendingSession(TENANT_A, VENUE_A1);
        CustomerSession s2 = activeSession(TENANT_A, VENUE_A1);
        when(repository.findByTenantIdAndResourceIdAndStateIn(
                eq(TENANT_A), eq(RESOURCE_1), any())
        ).thenReturn(List.of(s1, s2));

        int revoked = service.revokeByResource(TENANT_A, RESOURCE_1);

        assertThat(revoked).isEqualTo(2);
        assertThat(s1.getEndReason()).isEqualTo(EndReason.REVOKED);
        assertThat(s2.getEndReason()).isEqualTo(EndReason.REVOKED);
        verify(revocationRegistry, times(2)).revoke(any(), any());
    }

    private static CustomerSession pendingSession(UUID tenantId, UUID venueId) {
        CustomerSession session = CustomerSession.newPending(
                UUID.randomUUID(),
                tenantId,
                venueId,
                RESOURCE_1,
                MOBILE_HASH,
                MASKED_MOBILE,
                NOW.minusSeconds(60),
                NOW.plusSeconds(21600)
        );
        session.applyTransition(SessionState.PENDING_STAFF_CONFIRMATION, null, null, NOW.minusSeconds(60));
        return session;
    }

    private static CustomerSession activeSession(UUID tenantId, UUID venueId) {
        CustomerSession s = pendingSession(tenantId, venueId);
        s.applyTransition(SessionState.ACTIVE, null, UUID.randomUUID(), NOW.minusSeconds(30));
        return s;
    }
}
