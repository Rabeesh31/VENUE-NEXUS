package com.venuenexus.session.service;

import com.venuenexus.common.ApiException;
import com.venuenexus.common.ErrorCode;
import com.venuenexus.port.AuditPort;
import com.venuenexus.port.CartPort;
import com.venuenexus.port.CustomerSessionPort;
import com.venuenexus.port.OutboxPort;
import com.venuenexus.port.ResourcePort;
import com.venuenexus.port.SessionBillPort;
import com.venuenexus.security.StaffAccessPolicy;
import com.venuenexus.session.api.SessionState;
import com.venuenexus.session.api.SessionView;
import com.venuenexus.session.config.SessionProperties;
import com.venuenexus.session.domain.CustomerSession;
import com.venuenexus.session.repository.CustomerSessionRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class Phase4And5IntegrationContractTest {

    private static final Instant NOW = Instant.parse("2026-12-09T10:00:00Z");
    private static final UUID TENANT_A = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID VENUE_A1 = UUID.fromString("aaaa1111-1111-1111-1111-111111111111");
    private static final UUID RESOURCE_1 = UUID.fromString("cccc1111-1111-1111-1111-111111111111");

    @Test
    void sessionPortAdapterSupportsPhase5OtpCreateAndQrRevoke() {
        CustomerSessionRepository repo = mock(CustomerSessionRepository.class);
        CartPort cartPort = mock(CartPort.class);
        SessionServiceImpl service = new SessionServiceImpl(
                repo, mock(AuditPort.class), mock(OutboxPort.class), mock(ResourcePort.class),
                cartPort, mock(SessionBillPort.class), new StaffAccessPolicy(),
                (sid, tid, rid, exp) -> "signed-cred", mock(SessionRevocationRegistry.class),
                new SessionProperties(), new SimpleMeterRegistry(), Clock.fixed(NOW, ZoneOffset.UTC)
        );
        when(repo.saveAndFlush(any(CustomerSession.class))).thenAnswer(inv -> inv.getArgument(0));

        UUID qrId = UUID.randomUUID();
        UUID otpId = UUID.randomUUID();
        CustomerSessionPort adapter = new SessionPortAdapter(service);

        CustomerSessionPort.PendingSessionResult created = adapter.createPending(
                new CustomerSessionPort.CreateSessionCommand(
                        TENANT_A, VENUE_A1, RESOURCE_1, qrId, otpId, "a".repeat(64), "+91 ****** 3210"
                )
        );
        assertThat(created.sessionState()).isEqualTo("PENDING_STAFF_CONFIRMATION");
        assertThat(created.sessionCredential()).isEqualTo("signed-cred");

        CustomerSession pending = CustomerSession.newPending(
                created.sessionId(), TENANT_A, VENUE_A1, RESOURCE_1, qrId, otpId,
                "a".repeat(64), "+91 ****** 3210", NOW, NOW.plusSeconds(3600)
        );
        pending.applyTransition(SessionState.PENDING_STAFF_CONFIRMATION, null, null, NOW);
        when(repo.findByTenantIdAndQrCredentialIdAndStateIn(
                eq(TENANT_A), eq(qrId), any()
        )).thenReturn(List.of(pending));

        int revoked = adapter.revokeByQrCredential(TENANT_A, qrId);
        assertThat(revoked).isEqualTo(1);
        verify(cartPort).clear(TENANT_A, created.sessionId());
    }

    @Test
    void requireActiveAndOwnedSessionValidatePhase4Invariants() {
        CustomerSessionRepository repo = mock(CustomerSessionRepository.class);
        SessionServiceImpl service = new SessionServiceImpl(
                repo, mock(AuditPort.class), mock(OutboxPort.class), mock(ResourcePort.class),
                mock(CartPort.class), mock(SessionBillPort.class), new StaffAccessPolicy(),
                (sid, tid, rid, exp) -> "cred", mock(SessionRevocationRegistry.class),
                new SessionProperties(), new SimpleMeterRegistry(), Clock.fixed(NOW, ZoneOffset.UTC)
        );

        CustomerSession pending = CustomerSession.newPending(
                UUID.randomUUID(), TENANT_A, VENUE_A1, RESOURCE_1, "b".repeat(64), "+91 ****** 4444",
                NOW.minusSeconds(60), NOW.plusSeconds(3600)
        );
        pending.applyTransition(SessionState.PENDING_STAFF_CONFIRMATION, null, null, NOW.minusSeconds(60));
        when(repo.findByTenantIdAndId(TENANT_A, pending.getId())).thenReturn(Optional.of(pending));

        assertThatThrownBy(() -> service.requireActiveSession(TENANT_A, pending.getId()))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.SESSION_NOT_ACTIVE);

        assertThat(service.requireOwnedSession(TENANT_A, pending.getId()).state())
                .isEqualTo(SessionState.PENDING_STAFF_CONFIRMATION);

        pending.applyTransition(SessionState.ACTIVE, null, UUID.randomUUID(), NOW.minusSeconds(30));
        SessionView activeView = service.requireActiveSession(TENANT_A, pending.getId());
        assertThat(activeView.state()).isEqualTo(SessionState.ACTIVE);

        pending.touchActivity(NOW.minusSeconds(20 * 60L));
        assertThatThrownBy(() -> service.requireActiveSession(TENANT_A, pending.getId()))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.SESSION_EXPIRED);
    }
}
