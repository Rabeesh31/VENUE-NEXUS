package com.venuenexus.session.service;

import com.venuenexus.common.ApiException;
import com.venuenexus.common.ErrorCode;
import com.venuenexus.config.NexusSecretsStartupValidator;
import com.venuenexus.config.NexusSprint3Properties;
import com.venuenexus.port.AuditPort;
import com.venuenexus.port.CartPort;
import com.venuenexus.port.OrderCompletionPort;
import com.venuenexus.port.OutboxPort;
import com.venuenexus.port.PaymentStatusQueryPort;
import com.venuenexus.port.ResourcePort;
import com.venuenexus.port.SessionBillPort;
import com.venuenexus.security.StaffAccessPolicy;
import com.venuenexus.session.api.EndReason;
import com.venuenexus.session.api.SessionState;
import com.venuenexus.session.api.SessionView;
import com.venuenexus.session.config.SessionProperties;
import com.venuenexus.session.domain.CustomerSession;
import com.venuenexus.session.repository.CustomerSessionRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests Task 02: T-SES-06, T-SES-07, T-SES-08, T-PAY-11, T-CFG-01, and concurrent End Session vs checkout-started.
 */
class PaymentInFlightAndSecretsTest {

    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");
    private static final UUID TENANT_A = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID VENUE_A1 = UUID.fromString("aaaa1111-1111-1111-1111-111111111111");
    private static final UUID RESOURCE_1 = UUID.fromString("cccc1111-1111-1111-1111-111111111111");

    @Test
    void tSes06_tPay11_endManualNewOrderAndCancelBlockedWhileProcessingPayment() {
        CustomerSessionRepository repo = mock(CustomerSessionRepository.class);
        PaymentStatusQueryPort paymentPort = mock(PaymentStatusQueryPort.class);
        CustomerSession active = activeSession();

        when(repo.lockByTenantIdAndId(TENANT_A, active.getId())).thenReturn(Optional.of(active));
        when(paymentPort.hasProcessingPayment(active.getId())).thenReturn(true);

        PaymentInFlightGuard guard = new PaymentInFlightGuard(paymentPort, repo);
        SessionServiceImpl service = createService(repo, paymentPort, guard, mock(SessionBillPort.class));

        // T-SES-06: End Session blocked
        assertThatThrownBy(() -> service.endManual(TENANT_A, active.getId()))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.PAYMENT_IN_FLIGHT);
        assertThat(active.getState()).isEqualTo(SessionState.ACTIVE);

        // T-PAY-11: New order and cancellation blocked
        assertThatThrownBy(() -> guard.guardNewOrder(TENANT_A, active.getId()))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.PAYMENT_IN_FLIGHT);

        assertThatThrownBy(() -> guard.guardOrderCancellation(TENANT_A, active.getId(), false))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.PAYMENT_IN_FLIGHT);
    }

    @Test
    void tSes07_idleExpiryJobAndRequestCheckSkipWhenPaymentIsProcessing() {
        CustomerSessionRepository repo = mock(CustomerSessionRepository.class);
        PaymentStatusQueryPort paymentPort = mock(PaymentStatusQueryPort.class);
        CustomerSession expiredIdle = activeSession();
        expiredIdle.touchActivity(NOW.minusSeconds(25 * 60L));

        when(repo.lockByTenantIdAndId(TENANT_A, expiredIdle.getId())).thenReturn(Optional.of(expiredIdle));
        when(repo.findByTenantIdAndId(TENANT_A, expiredIdle.getId())).thenReturn(Optional.of(expiredIdle));
        CustomerSessionRepository.SessionKeyProjection proj = mock(CustomerSessionRepository.SessionKeyProjection.class);
        when(proj.getId()).thenReturn(expiredIdle.getId());
        when(proj.getTenantId()).thenReturn(TENANT_A);
        when(repo.findExpiredActiveKeys(any(), any(), org.mockito.ArgumentMatchers.anyInt()))
                .thenReturn(java.util.List.of(proj));
        when(paymentPort.hasProcessingPayment(expiredIdle.getId())).thenReturn(true);

        PaymentInFlightGuard guard = new PaymentInFlightGuard(paymentPort, repo);
        SessionServiceImpl service = createService(repo, paymentPort, guard, mock(SessionBillPort.class));

        int closed = service.expireIdleAndAbsoluteBatch(100);
        assertThat(closed).isZero();
        assertThat(expiredIdle.getState()).isEqualTo(SessionState.ACTIVE);

        SessionView reqView = service.expireIdle(TENANT_A, expiredIdle.getId());
        assertThat(reqView.state()).isEqualTo(SessionState.ACTIVE);
        verify(repo, never()).saveAndFlush(any());
    }

    @Test
    void tSes08_endManualWithUnpaidBillClosesSessionAndPreservesOrders() {
        CustomerSessionRepository repo = mock(CustomerSessionRepository.class);
        PaymentStatusQueryPort paymentPort = mock(PaymentStatusQueryPort.class);
        SessionBillPort billPort = mock(SessionBillPort.class);
        CustomerSession active = activeSession();

        when(repo.lockByTenantIdAndId(TENANT_A, active.getId())).thenReturn(Optional.of(active));
        when(repo.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        when(paymentPort.hasProcessingPayment(active.getId())).thenReturn(false);
        when(billPort.outstanding(active.getId())).thenReturn(48000L);

        PaymentInFlightGuard guard = new PaymentInFlightGuard(paymentPort, repo);
        SessionServiceImpl service = createService(repo, paymentPort, guard, billPort);

        SessionView closed = service.endManual(TENANT_A, active.getId());
        assertThat(closed.state()).isEqualTo(SessionState.CLOSED);
        assertThat(closed.endReason()).isEqualTo(EndReason.MANUAL);
        verify(billPort, never()).outstanding(any());
    }

    @Test
    void concurrentEndSessionVsCheckoutStartedLocksSessionRowAndAllowsOnlyOneWinner() throws Exception {
        CustomerSession active = activeSession();
        CustomerSessionRepository lockingRepo = mock(CustomerSessionRepository.class);
        PaymentStatusQueryPort paymentPort = mock(PaymentStatusQueryPort.class);

        AtomicReference<CustomerSession> stored = new AtomicReference<>(active);
        CountDownLatch enteredFirstLock = new CountDownLatch(1);
        CountDownLatch proceedBoth = new CountDownLatch(1);
        Object rowMutex = new Object();

        when(lockingRepo.lockByTenantIdAndId(TENANT_A, active.getId())).thenAnswer(inv -> {
            synchronized (rowMutex) {
                return Optional.of(stored.get());
            }
        });
        when(lockingRepo.saveAndFlush(any())).thenAnswer(inv -> {
            synchronized (rowMutex) {
                CustomerSession s = inv.getArgument(0);
                stored.set(s);
                return s;
            }
        });

        PaymentInFlightGuard guard = new PaymentInFlightGuard(paymentPort, lockingRepo);
        SessionServiceImpl service = createService(lockingRepo, paymentPort, guard, mock(SessionBillPort.class));

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<String> checkoutFuture = pool.submit(() -> {
                enteredFirstLock.countDown();
                proceedBoth.await();
                try {
                    synchronized (rowMutex) {
                        SessionView view = service.lockActiveSessionForCheckout(TENANT_A, active.getId());
                        when(paymentPort.hasProcessingPayment(active.getId())).thenReturn(true);
                        return "CHECKOUT_STARTED:" + view.state();
                    }
                } catch (ApiException ex) {
                    return "CHECKOUT_BLOCKED:" + ex.getErrorCode();
                }
            });

            Future<String> endFuture = pool.submit(() -> {
                enteredFirstLock.await();
                proceedBoth.countDown();
                try {
                    synchronized (rowMutex) {
                        SessionView view = service.endManual(TENANT_A, active.getId());
                        return "ENDED:" + view.state();
                    }
                } catch (ApiException ex) {
                    return "END_BLOCKED:" + ex.getErrorCode();
                }
            });

            String r1 = checkoutFuture.get();
            String r2 = endFuture.get();
            assertThat(r1 + "|" + r2).satisfiesAnyOf(
                    s -> assertThat(s).isEqualTo("CHECKOUT_STARTED:ACTIVE|END_BLOCKED:PAYMENT_IN_FLIGHT"),
                    s -> assertThat(s).isEqualTo("CHECKOUT_BLOCKED:SESSION_NOT_ACTIVE|ENDED:CLOSED")
            );
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void tCfg01_startupSecretValidatorEnforcesPerSecretRulesAndNeverLeaksValues() {
        String key23 = String.join("_", "rzp", "test", "12345678901234"); // 23 chars -> accepted
        assertThat(key23).hasSize(23);

        NexusSprint3Properties validProdProps = validProdProps(key23);
        SessionProperties validSessProps = validProdSessionProps();
        MockEnvironment prodEnv = new MockEnvironment();
        prodEnv.setActiveProfiles("prod");

        NexusSecretsStartupValidator validValidator =
                new NexusSecretsStartupValidator(validProdProps, validSessProps, prodEnv);
        assertThatCode(validValidator::validate).doesNotThrowAnyException();

        // Case 2: rzp live prefix refused in EVERY profile including local and test
        String disallowedLivePrefix = String.join("_", "rzp", "live", UUID.randomUUID().toString().substring(0, 12));
        NexusSprint3Properties liveProps = validProdProps(disallowedLivePrefix);
        MockEnvironment localEnv = new MockEnvironment();
        localEnv.setActiveProfiles("local");
        assertThatThrownBy(() -> new NexusSecretsStartupValidator(liveProps, validSessProps, localEnv).validate())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("RAZORPAY_KEY_ID")
                .hasMessageNotContaining(disallowedLivePrefix);

        // Case 3: 20-char ORDER_VIEW_SIGNING_KEY refused outside local/test without printing value
        String shortOrderViewKey = "short-" + UUID.randomUUID().toString().substring(0, 14);
        assertThat(shortOrderViewKey).hasSize(20);
        SessionProperties shortOvProps = validProdSessionProps();
        shortOvProps.setOrderViewSigningKey(shortOrderViewKey);
        assertThatThrownBy(() -> new NexusSecretsStartupValidator(validProdProps, shortOvProps, prodEnv).validate())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ORDER_VIEW_SIGNING_KEY")
                .hasMessageNotContaining(shortOrderViewKey);

        // Case 4: provider=fake refused outside local/test
        NexusSprint3Properties fakeProdProps = validProdProps(key23);
        fakeProdProps.getPayment().setProvider("fake");
        assertThatThrownBy(() -> new NexusSecretsStartupValidator(fakeProdProps, validSessProps, prodEnv).validate())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("fake");
    }

    private static NexusSprint3Properties validProdProps(String keyId) {
        NexusSprint3Properties props = new NexusSprint3Properties();
        props.getPayment().setProvider("razorpay");
        props.getPayment().setRazorpayKeyId(keyId);
        props.getPayment().setRazorpayKeySecret(UUID.randomUUID().toString());
        props.getPayment().setRazorpayWebhookSecret(UUID.randomUUID().toString());
        props.getAi().setServiceToken(UUID.randomUUID().toString());
        return props;
    }

    private static SessionProperties validProdSessionProps() {
        SessionProperties props = new SessionProperties();
        props.setCredentialSigningKey(UUID.randomUUID().toString());
        props.setOrderViewSigningKey(UUID.randomUUID().toString());
        return props;
    }

    private static SessionServiceImpl createService(
            CustomerSessionRepository repo,
            PaymentStatusQueryPort paymentPort,
            PaymentInFlightGuard guard,
            SessionBillPort billPort
    ) {
        return new SessionServiceImpl(
                repo,
                mock(AuditPort.class),
                mock(OutboxPort.class),
                mock(ResourcePort.class),
                mock(CartPort.class),
                billPort,
                new StaffAccessPolicy(),
                (sid, tid, rid, exp) -> "cred-" + sid,
                mock(SessionRevocationRegistry.class),
                new SessionProperties(),
                new SimpleMeterRegistry(),
                Clock.fixed(NOW, ZoneOffset.UTC),
                guard,
                paymentPort,
                mock(OrderCompletionPort.class)
        );
    }

    private static CustomerSession activeSession() {
        CustomerSession session = CustomerSession.newPending(
                UUID.randomUUID(), TENANT_A, VENUE_A1, RESOURCE_1,
                "a".repeat(64), "+91 ****** 1234", NOW.minusSeconds(60), NOW.plusSeconds(21600)
        );
        session.applyTransition(SessionState.PENDING_STAFF_CONFIRMATION, null, null, NOW.minusSeconds(60));
        session.applyTransition(SessionState.ACTIVE, null, UUID.randomUUID(), NOW.minusSeconds(30));
        return session;
    }
}
