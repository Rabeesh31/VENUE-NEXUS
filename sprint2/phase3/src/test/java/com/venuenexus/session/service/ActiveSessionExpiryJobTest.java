package com.venuenexus.session.service;

import com.venuenexus.port.AuditPort;
import com.venuenexus.port.CartPort;
import com.venuenexus.port.OutboxPort;
import com.venuenexus.port.ResourcePort;
import com.venuenexus.port.SessionBillPort;
import com.venuenexus.security.StaffAccessPolicy;
import com.venuenexus.session.api.EndReason;
import com.venuenexus.session.api.SessionState;
import com.venuenexus.session.config.SessionProperties;
import com.venuenexus.session.domain.CustomerSession;
import com.venuenexus.session.repository.CustomerSessionRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ActiveSessionExpiryJobTest {

    private static final Instant NOW = Instant.parse("2026-12-08T16:00:00Z");
    private static final UUID TENANT_A = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID VENUE_A1 = UUID.fromString("aaaa1111-1111-1111-1111-111111111111");
    private static final UUID RESOURCE_1 = UUID.fromString("cccc1111-1111-1111-1111-111111111111");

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

    private SessionServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new SessionServiceImpl(
                repository, auditPort, outboxPort, resourcePort, cartPort, sessionBillPort,
                new StaffAccessPolicy(), credentialIssuer, revocationRegistry,
                new SessionProperties(), new SimpleMeterRegistry(), Clock.fixed(NOW, ZoneOffset.UTC)
        );
    }

    @Test
    void expiresIdleAndAbsoluteSessionsWithIdleEndReasonAndSkipsConflicts() {
        CustomerSession idleExpired = activeSession(NOW.minusSeconds(20 * 60L), NOW.plusSeconds(3600));
        CustomerSession absoluteExpired = activeSession(NOW.minusSeconds(120), NOW.minusSeconds(5));
        CustomerSession raced = activeSession(NOW.minusSeconds(25 * 60L), NOW.plusSeconds(3600));

        CustomerSessionRepository.SessionKeyProjection k1 = mockKey(idleExpired.getId(), TENANT_A);
        CustomerSessionRepository.SessionKeyProjection k2 = mockKey(absoluteExpired.getId(), TENANT_A);
        CustomerSessionRepository.SessionKeyProjection k3 = mockKey(raced.getId(), TENANT_A);

        when(repository.findExpiredActiveKeys(NOW.minusSeconds(15 * 60L), NOW, 100))
                .thenReturn(List.of(k1, k2, k3));
        when(repository.findByTenantIdAndId(TENANT_A, idleExpired.getId())).thenReturn(Optional.of(idleExpired));
        when(repository.findByTenantIdAndId(TENANT_A, absoluteExpired.getId())).thenReturn(Optional.of(absoluteExpired));
        when(repository.findByTenantIdAndId(TENANT_A, raced.getId())).thenReturn(Optional.of(raced));

        when(repository.saveAndFlush(idleExpired)).thenReturn(idleExpired);
        when(repository.saveAndFlush(absoluteExpired)).thenReturn(absoluteExpired);
        when(repository.saveAndFlush(raced))
                .thenThrow(new ObjectOptimisticLockingFailureException(CustomerSession.class, raced.getId()));

        ActiveSessionExpiryJob job = new ActiveSessionExpiryJob(service);
        job.expireIdleAndAbsoluteSessions();

        assertThat(idleExpired.getState()).isEqualTo(SessionState.CLOSED);
        assertThat(idleExpired.getEndReason()).isEqualTo(EndReason.IDLE);
        assertThat(absoluteExpired.getState()).isEqualTo(SessionState.CLOSED);
        assertThat(absoluteExpired.getEndReason()).isEqualTo(EndReason.IDLE);

        verify(cartPort, times(2)).clear(org.mockito.ArgumentMatchers.eq(TENANT_A), org.mockito.ArgumentMatchers.any());
        verify(revocationRegistry, times(2)).revoke(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());

        ArgumentCaptor<OutboxPort.OutboxEntry> outboxCaptor = ArgumentCaptor.forClass(OutboxPort.OutboxEntry.class);
        verify(outboxPort, times(2)).append(outboxCaptor.capture());
        assertThat(outboxCaptor.getAllValues())
                .extracting(e -> e.payload().get("endReason"))
                .containsOnly("IDLE");
    }

    private static CustomerSession activeSession(Instant lastActivityAt, Instant expiresAt) {
        Instant createdAt = NOW.minusSeconds(6 * 3600L);
        CustomerSession session = CustomerSession.newPending(
                UUID.randomUUID(), TENANT_A, VENUE_A1, RESOURCE_1, "d".repeat(64), "+91 ****** 9999",
                createdAt, expiresAt
        );
        session.applyTransition(SessionState.PENDING_STAFF_CONFIRMATION, null, null, createdAt);
        session.applyTransition(SessionState.ACTIVE, null, UUID.randomUUID(), createdAt.plusSeconds(10));
        session.touchActivity(lastActivityAt);
        return session;
    }

    private static CustomerSessionRepository.SessionKeyProjection mockKey(UUID id, UUID tenantId) {
        CustomerSessionRepository.SessionKeyProjection p = mock(CustomerSessionRepository.SessionKeyProjection.class);
        when(p.getId()).thenReturn(id);
        when(p.getTenantId()).thenReturn(tenantId);
        return p;
    }
}
