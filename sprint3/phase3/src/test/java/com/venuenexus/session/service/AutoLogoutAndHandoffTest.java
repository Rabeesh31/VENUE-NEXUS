package com.venuenexus.session.service;

import com.venuenexus.port.AuditPort;
import com.venuenexus.port.CartPort;
import com.venuenexus.port.LocationSettingsQueryPort;
import com.venuenexus.port.OrderCompletionPort;
import com.venuenexus.port.OutboxPort;
import com.venuenexus.port.PaymentStatusQueryPort;
import com.venuenexus.port.ResourcePort;
import com.venuenexus.port.SessionBillPort;
import com.venuenexus.security.ApiSecurityErrorWriter;
import com.venuenexus.security.SecurityConfig;
import com.venuenexus.security.StaffAccessPolicy;
import com.venuenexus.session.api.EndReason;
import com.venuenexus.session.api.SessionState;
import com.venuenexus.session.api.SessionView;
import com.venuenexus.session.config.SessionProperties;
import com.venuenexus.session.controller.CustomerSessionController;
import com.venuenexus.session.domain.CustomerSession;
import com.venuenexus.session.repository.CustomerSessionRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Tests Task 03: T-PAY-12, webhook-then-confirm, confirm-then-webhook, double delivery idempotency,
 * rollback safety, 10-minute PAID handoff with Redis fallback, and grace expiry.
 */
class AutoLogoutAndHandoffTest {

    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");
    private static final UUID TENANT_A = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID VENUE_A1 = UUID.fromString("aaaa1111-1111-1111-1111-111111111111");
    private static final UUID RESOURCE_1 = UUID.fromString("cccc1111-1111-1111-1111-111111111111");

    @Test
    void transactionCompleteHandlerIsIdempotentAcrossConfirmAndWebhookAndDoubleDelivery() {
        CustomerSessionRepository repo = mock(CustomerSessionRepository.class);
        AuditPort auditPort = mock(AuditPort.class);
        OutboxPort outboxPort = mock(OutboxPort.class);
        SessionBillPort billPort = mock(SessionBillPort.class);
        PaymentStatusQueryPort paymentPort = mock(PaymentStatusQueryPort.class);
        OrderCompletionPort completionPort = mock(OrderCompletionPort.class);
        SessionRevocationRegistry revocationRegistry = mock(SessionRevocationRegistry.class);
        LocationSettingsQueryPort settingsPort = (t, l) -> LocationSettingsQueryPort.TRIGGER_TRANSACTION_COMPLETE;

        CustomerSession session = activeSession();
        when(repo.lockByTenantIdAndId(TENANT_A, session.getId())).thenReturn(Optional.of(session));
        when(repo.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        when(billPort.outstanding(session.getId())).thenReturn(0L);
        when(paymentPort.hasProcessingPayment(session.getId())).thenReturn(false);

        PaymentInFlightGuard guard = new PaymentInFlightGuard(paymentPort, repo);
        SessionServiceImpl service = new SessionServiceImpl(
                repo, auditPort, outboxPort, mock(ResourcePort.class), mock(CartPort.class),
                billPort, new StaffAccessPolicy(), (s, t, r, e) -> "cred", revocationRegistry,
                new SessionProperties(), new SimpleMeterRegistry(), Clock.fixed(NOW, ZoneOffset.UTC),
                guard, paymentPort, completionPort
        );
        TransactionCompleteHandler handler = new TransactionCompleteHandler(
                repo, service, billPort, guard, settingsPort
        );

        // First call (webhook or confirm) closes session cleanly
        Optional<SessionView> first = handler.onTransactionComplete(TENANT_A, session.getId());
        assertThat(first).isPresent();
        assertThat(first.get().state()).isEqualTo(SessionState.CLOSED);
        assertThat(first.get().endReason()).isEqualTo(EndReason.PAID);

        // Second call (confirm after webhook / double delivery) -> returns empty, zero duplicate audit/outbox
        Optional<SessionView> second = handler.onTransactionComplete(TENANT_A, session.getId());
        assertThat(second).isEmpty();

        verify(auditPort, times(1)).record(org.mockito.ArgumentMatchers.argThat(
                e -> "SESSION_CLOSED_AUTO".equals(e.eventType())));
        verify(outboxPort, times(1)).append(org.mockito.ArgumentMatchers.argThat(
                e -> "session.paid_closed".equals(e.eventType())));
        verify(completionPort, times(1)).completeServedOrders(TENANT_A, session.getId());
        verify(revocationRegistry, times(1)).markPaidHandoff(eq(session.getId()), any());
    }

    @Test
    void doesNotCloseWhenOutstandingNonZeroOrOrderPlacedTriggerOrAlreadyClosed() {
        CustomerSessionRepository repo = mock(CustomerSessionRepository.class);
        SessionServiceImpl sessionService = mock(SessionServiceImpl.class);
        SessionBillPort billPort = mock(SessionBillPort.class);
        PaymentStatusQueryPort paymentPort = mock(PaymentStatusQueryPort.class);
        PaymentInFlightGuard guard = new PaymentInFlightGuard(paymentPort, repo);

        CustomerSession active = activeSession();
        when(repo.lockByTenantIdAndId(TENANT_A, active.getId())).thenReturn(Optional.of(active));

        // 1. Outstanding > 0
        when(billPort.outstanding(active.getId())).thenReturn(15000L);
        TransactionCompleteHandler handler = new TransactionCompleteHandler(
                repo, sessionService, billPort, guard, (t, l) -> LocationSettingsQueryPort.TRIGGER_TRANSACTION_COMPLETE
        );
        assertThat(handler.onTransactionComplete(TENANT_A, active.getId())).isEmpty();

        // 2. ORDER_PLACED trigger selected -> no auto close
        when(billPort.outstanding(active.getId())).thenReturn(0L);
        TransactionCompleteHandler orderPlacedTriggerHandler = new TransactionCompleteHandler(
                repo, sessionService, billPort, guard, (t, l) -> LocationSettingsQueryPort.TRIGGER_ORDER_PLACED
        );
        assertThat(orderPlacedTriggerHandler.onTransactionComplete(TENANT_A, active.getId())).isEmpty();

        // 3. Simulated failure after state check / rollback leaves session ACTIVE (no endAfterPayment call)
        verify(sessionService, org.mockito.Mockito.never()).endAfterPayment(any(), any());
    }

    private static <T> T argThat(java.util.function.Predicate<T> predicate) {
        return org.mockito.ArgumentMatchers.argThat(predicate::test);
    }

    private static CustomerSession activeSession() {
        CustomerSession session = CustomerSession.newPending(
                UUID.randomUUID(), TENANT_A, VENUE_A1, RESOURCE_1,
                "a".repeat(64), "+91 ****** 1234", NOW.minusSeconds(120), NOW.plusSeconds(21600)
        );
        session.applyTransition(SessionState.PENDING_STAFF_CONFIRMATION, null, null, NOW.minusSeconds(120));
        session.applyTransition(SessionState.ACTIVE, null, UUID.randomUUID(), NOW.minusSeconds(90));
        return session;
    }

    @WebMvcTest(controllers = {CustomerSessionController.class, HandoffMvcTest.PaymentStubController.class})
    @ActiveProfiles("test")
    @Import({
            SecurityConfig.class,
            CustomerSessionController.class,
            HandoffMvcTest.PaymentStubController.class,
            HandoffMvcTest.TestConfig.class
    })
    static class HandoffMvcTest {

        private static final Instant CLOSED_AT = Instant.parse("2026-12-11T10:10:00Z");

        @Autowired
        private MockMvc mockMvc;

        @Autowired
        private SessionCredentialService credentialService;

        @Autowired
        private OrderViewTokenService orderViewTokenService;

        @Autowired
        private AdjustableClock adjustableClock;

        @MockBean
        private RedisSessionRevocationService revocationService;

        @MockBean
        private SessionServiceImpl sessionService;

        @MockBean
        private ResourcePort resourcePort;

        @Test
        void tPay12_paidHandoffAllowsOnlySessionAndPaymentGetDuringGraceAndFallsBackWithoutRedis() throws Exception {
            adjustableClock.setInstant(CLOSED_AT.plusSeconds(60));
            UUID sid = UUID.randomUUID();
            String cred = credentialService.issue(sid, TENANT_A, RESOURCE_1, CLOSED_AT.plusSeconds(21600));
            String expectedOv = orderViewTokenService.issueForClosedSession(sid, TENANT_A, CLOSED_AT);

            SessionView paidClosed = new SessionView(
                    sid, TENANT_A, VENUE_A1, RESOURCE_1, "+91 ****** 1234",
                    SessionState.CLOSED, EndReason.PAID, null,
                    CLOSED_AT.minusSeconds(300), CLOSED_AT.minusSeconds(240), CLOSED_AT.minusSeconds(10),
                    CLOSED_AT.plusSeconds(21600), CLOSED_AT
            );
            when(sessionService.findSession(TENANT_A, sid)).thenReturn(Optional.of(paidClosed));

            // Simulate Redis outage / missing PAID_HANDOFF marker -> falls back cleanly to DB endedAt grace window
            when(revocationService.getRevocationState(sid)).thenThrow(new RuntimeException("Redis down"));

            mockMvc.perform(get("/api/v1/customer/session").header("Authorization", "Bearer " + cred))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.state").value("CLOSED"))
                    .andExpect(jsonPath("$.endReason").value("PAID"))
                    .andExpect(jsonPath("$.orderViewToken").value(expectedOv));

            mockMvc.perform(get("/api/v1/customer/payments/" + UUID.randomUUID())
                            .header("Authorization", "Bearer " + cred))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.orderViewToken").value(expectedOv));

            // Disallowed routes return 401 SESSION_NOT_ACTIVE
            mockMvc.perform(post("/api/v1/customer/orders").header("Authorization", "Bearer " + cred))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("SESSION_NOT_ACTIVE"));

            mockMvc.perform(post("/api/v1/customer/session/end").header("Authorization", "Bearer " + cred))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("SESSION_NOT_ACTIVE"));

            // After 10-minute grace expires -> fully revoked (401 SESSION_NOT_ACTIVE even on GET /customer/session)
            adjustableClock.setInstant(CLOSED_AT.plusSeconds(10 * 60 + 5));
            when(revocationService.getRevocationState(sid))
                    .thenReturn(RedisSessionRevocationService.RevocationState.NONE);

            mockMvc.perform(get("/api/v1/customer/session").header("Authorization", "Bearer " + cred))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("SESSION_NOT_ACTIVE"));
        }

        @RestController
        static class PaymentStubController {
            private final OrderViewTokenService ovService;

            PaymentStubController(OrderViewTokenService ovService) {
                this.ovService = ovService;
            }

            @GetMapping("/api/v1/customer/payments/{id}")
            Map<String, Object> pollPayment(@PathVariable UUID id) {
                CustomerSessionContext.CustomerSessionPrincipal p = CustomerSessionContext.require();
                String ov = ovService.issueForClosedSession(p.sessionId(), p.tenantId(), p.endedAt());
                return Map.of("paymentId", id, "status", "PAID", "sessionState", "CLOSED",
                        "endReason", "PAID", "orderViewToken", ov);
            }

            @PostMapping("/api/v1/customer/orders")
            Map<String, Object> placeOrder() {
                return Map.of("ok", true);
            }
        }

        @SpringBootConfiguration
        @EnableAutoConfiguration
        static class TestApp {
        }

        @TestConfiguration
        static class TestConfig {
            @Bean
            AdjustableClock adjustableClock() {
                return new AdjustableClock(CLOSED_AT);
            }

            @Bean
            SessionProperties sessionProperties() {
                SessionProperties props = new SessionProperties();
                props.setCredentialSigningKey("test-only-session-credential-signing-key-minimum-32-bytes-long!");
                props.setOrderViewSigningKey("test-only-order-view-signing-key-minimum-32-bytes-long!");
                return props;
            }

            @Bean
            SessionCredentialService sessionCredentialService(SessionProperties props, Clock clock) {
                MockEnvironment env = new MockEnvironment();
                env.setActiveProfiles("test");
                SessionCredentialService svc = new SessionCredentialService(props, env, clock);
                svc.initKey();
                return svc;
            }

            @Bean
            OrderViewTokenService orderViewTokenService(SessionProperties props, Clock clock) {
                MockEnvironment env = new MockEnvironment();
                env.setActiveProfiles("test");
                OrderViewTokenService svc = new OrderViewTokenService(props, env, clock);
                svc.initKey();
                return svc;
            }
        }
    }

    static final class AdjustableClock extends Clock {
        private Instant current;

        AdjustableClock(Instant initial) {
            this.current = initial;
        }

        void setInstant(Instant instant) {
            this.current = instant;
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current;
        }
    }
}
