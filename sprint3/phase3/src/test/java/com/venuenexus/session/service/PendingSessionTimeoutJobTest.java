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
import com.venuenexus.session.controller.PendingSessionPage;
import com.venuenexus.session.domain.CustomerSession;
import com.venuenexus.session.repository.CustomerSessionRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PendingSessionTimeoutJobTest {

    private static final Instant NOW = Instant.parse("2026-12-08T10:15:00Z");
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
    void tSes02_pendingOlderThan10MinutesIsRevokedAndConcurrentLockConflictIsSkipped() {
        CustomerSession expired1 = pendingAt(NOW.minusSeconds(11 * 60L));
        CustomerSession expired2 = pendingAt(NOW.minusSeconds(12 * 60L));

        CustomerSessionRepository.SessionKeyProjection k1 = mockKey(expired1.getId(), TENANT_A);
        CustomerSessionRepository.SessionKeyProjection k2 = mockKey(expired2.getId(), TENANT_A);

        Instant expectedCutoff = NOW.minusSeconds(10 * 60L);
        when(repository.findExpiredPendingKeys(expectedCutoff, 100)).thenReturn(List.of(k1, k2));
        when(repository.findByTenantIdAndId(TENANT_A, expired1.getId())).thenReturn(Optional.of(expired1));
        when(repository.findByTenantIdAndId(TENANT_A, expired2.getId())).thenReturn(Optional.of(expired2));

        // Simulate another instance/staff winning the optimistic lock on expired1
        when(repository.saveAndFlush(expired1))
                .thenThrow(new ObjectOptimisticLockingFailureException(CustomerSession.class, expired1.getId()));
        when(repository.saveAndFlush(expired2)).thenReturn(expired2);

        PendingSessionTimeoutJob job = new PendingSessionTimeoutJob(service);
        job.revokeExpiredPendingSessions();

        assertThat(expired2.getState()).isEqualTo(SessionState.CLOSED);
        assertThat(expired2.getEndReason()).isEqualTo(EndReason.REVOKED);
        verify(cartPort).clear(TENANT_A, expired2.getId());
        verify(revocationRegistry).revoke(expired2.getId(), expired2.getExpiresAt());

        ArgumentCaptor<OutboxPort.OutboxEntry> outboxCaptor = ArgumentCaptor.forClass(OutboxPort.OutboxEntry.class);
        verify(outboxPort).append(outboxCaptor.capture());
        assertThat(outboxCaptor.getValue().eventType()).isEqualTo("session.ended");
        assertThat(outboxCaptor.getValue().payload()).containsEntry("endReason", "REVOKED");
    }

    @Test
    void listPendingCapsPageSizeAt100() {
        when(repository.findByTenantIdAndVenueIdInAndStateOrderByCreatedAtAsc(
                eq(TENANT_A), eq(Set.of(VENUE_A1)), eq(SessionState.PENDING_STAFF_CONFIRMATION), any(Pageable.class)
        )).thenReturn(new PageImpl<>(List.of()));

        PendingSessionPage page = service.listPending(
                new com.venuenexus.session.api.StaffActor(UUID.randomUUID(), TENANT_A, Set.of(VENUE_A1), Set.of("STAFF")),
                0,
                500
        );

        assertThat(page.items()).isEmpty();
        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).findByTenantIdAndVenueIdInAndStateOrderByCreatedAtAsc(
                eq(TENANT_A), eq(Set.of(VENUE_A1)), eq(SessionState.PENDING_STAFF_CONFIRMATION), pageableCaptor.capture()
        );
        assertThat(pageableCaptor.getValue().getPageSize()).isEqualTo(100);
    }

    private static CustomerSession pendingAt(Instant createdAt) {
        CustomerSession session = CustomerSession.newPending(
                UUID.randomUUID(), TENANT_A, VENUE_A1, RESOURCE_1, "e".repeat(64), "+91 ****** 4321",
                createdAt, createdAt.plusSeconds(6 * 3600L)
        );
        session.applyTransition(SessionState.PENDING_STAFF_CONFIRMATION, null, null, createdAt);
        return session;
    }

    private static CustomerSessionRepository.SessionKeyProjection mockKey(UUID id, UUID tenantId) {
        CustomerSessionRepository.SessionKeyProjection p = mock(CustomerSessionRepository.SessionKeyProjection.class);
        when(p.getId()).thenReturn(id);
        when(p.getTenantId()).thenReturn(tenantId);
        return p;
    }
}
