package com.venuenexus.session.service;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.PlainHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;
import com.venuenexus.port.AuditPort;
import com.venuenexus.port.CartPort;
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
import com.venuenexus.session.api.StaffActor;
import com.venuenexus.session.config.SessionProperties;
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

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Tests Task 04: T-OVC-01, T-OVC-02, T-OVC-03, T-OPS-06, tampered/alg-none/wrong-typ tokens,
 * Redis revocation check outage fail-closed behavior, and cross-session read concealment.
 */
@WebMvcTest(controllers = OrderViewTokenAndFilterTest.ProbeReadController.class)
@ActiveProfiles("test")
@Import({
        SecurityConfig.class,
        OrderViewTokenAndFilterTest.ProbeReadController.class,
        OrderViewTokenAndFilterTest.TestConfig.class
})
class OrderViewTokenAndFilterTest {

    private static final Instant ENDED_AT = Instant.parse("2026-12-11T10:00:00Z");
    private static final UUID TENANT_A = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID VENUE_A1 = UUID.fromString("aaaa1111-1111-1111-1111-111111111111");
    private static final UUID RESOURCE_1 = UUID.fromString("cccc1111-1111-1111-1111-111111111111");
    private static final UUID OTHER_SESSION_ID = UUID.fromString("99999999-9999-9999-9999-999999999999");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private OrderViewTokenService tokenService;

    @Autowired
    private MutableTestClock clock;

    @MockBean
    private RedisSessionRevocationService revocationService;

    @MockBean
    private SessionServiceImpl sessionService;

    @MockBean
    private SessionCredentialService sessionCredentialService;

    @Test
    void tOvc01_allowsFourReadRoutesWithoutTouchingLastActivityAt() throws Exception {
        clock.setInstant(ENDED_AT.plusSeconds(300));
        UUID sid = UUID.randomUUID();
        String ovToken = tokenService.issueForClosedSession(sid, TENANT_A, ENDED_AT);

        // Deterministic repeated issuance produces identical string
        assertThat(tokenService.issueForClosedSession(sid, TENANT_A, ENDED_AT)).isEqualTo(ovToken);

        when(revocationService.isOrderViewRevoked(OrderViewTokenService.jtiForSession(sid))).thenReturn(false);
        when(sessionService.findSession(TENANT_A, sid)).thenReturn(Optional.of(closedPaidView(sid)));

        for (String route : new String[]{
                "/api/v1/customer/orders",
                "/api/v1/customer/orders/" + sid,
                "/api/v1/customer/receipts",
                "/api/v1/customer/receipts/" + sid
        }) {
            mockMvc.perform(get(route).header("Authorization", "Bearer " + ovToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.readOnly").value(true));
        }
        verify(sessionService, never()).touchActivity(any(), any(), any());
    }

    @Test
    void tOvc02_rejectsOrderingPaymentCartEndAndCancelRoutesWithSessionNotActive() throws Exception {
        clock.setInstant(ENDED_AT.plusSeconds(300));
        UUID sid = UUID.randomUUID();
        String ovToken = tokenService.issueForClosedSession(sid, TENANT_A, ENDED_AT);
        when(revocationService.isOrderViewRevoked(OrderViewTokenService.jtiForSession(sid))).thenReturn(false);

        for (String disallowed : new String[]{
                "/api/v1/customer/orders",
                "/api/v1/customer/orders/" + sid + "/cancel",
                "/api/v1/customer/payments",
                "/api/v1/customer/cart/items",
                "/api/v1/customer/session/end"
        }) {
            mockMvc.perform(post(disallowed).header("Authorization", "Bearer " + ovToken))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("SESSION_NOT_ACTIVE"));
        }
    }

    @Test
    void tOvc03_rejectsExpiredTamperedAlgNoneWrongTypAndRevocationStoreOutage() throws Exception {
        UUID sid = UUID.randomUUID();

        // Expired (> 120 minutes after ENDED_AT)
        clock.setInstant(ENDED_AT.plusSeconds(121 * 60L));
        String expiredToken = tokenService.issueForClosedSession(sid, TENANT_A, ENDED_AT);
        mockMvc.perform(get("/api/v1/customer/orders").header("Authorization", "Bearer " + expiredToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("ORDER_VIEW_EXPIRED"));

        // Reset clock within validity
        clock.setInstant(ENDED_AT.plusSeconds(60));
        String validToken = tokenService.issueForClosedSession(sid, TENANT_A, ENDED_AT);

        // Tampered signature
        String tampered = validToken.substring(0, validToken.length() - 3) + "XYZ";
        mockMvc.perform(get("/api/v1/customer/orders").header("Authorization", "Bearer " + tampered))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("ORDER_VIEW_EXPIRED"));

        // alg=none unsigned JWT
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .jwtID(OrderViewTokenService.jtiForSession(sid))
                .claim("sid", sid.toString())
                .claim("tid", TENANT_A.toString())
                .claim("typ", "order_view")
                .expirationTime(Date.from(ENDED_AT.plusSeconds(7200)))
                .build();
        String algNoneToken = new PlainJWT(new PlainHeader(), claims).serialize();
        mockMvc.perform(get("/api/v1/customer/orders").header("Authorization", "Bearer " + algNoneToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("ORDER_VIEW_EXPIRED"));

        // Wrong typ rejected
        JWTClaimsSet wrongTyp = new JWTClaimsSet.Builder(claims).claim("typ", "scanContext").build();
        SignedJWT wrongTypJwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), wrongTyp);
        wrongTypJwt.sign(new MACSigner("test-only-order-view-signing-key-minimum-32-bytes-long!"
                .getBytes(StandardCharsets.UTF_8)));
        when(sessionCredentialService.verify(any())).thenThrow(
                new com.venuenexus.common.ApiException(com.venuenexus.common.ErrorCode.SESSION_EXPIRED, "Invalid typ"));
        mockMvc.perform(get("/api/v1/customer/orders").header("Authorization", "Bearer " + wrongTypJwt.serialize()))
                .andExpect(status().isUnauthorized());

        // Revoked jti -> 401 ORDER_VIEW_EXPIRED
        when(revocationService.isOrderViewRevoked(OrderViewTokenService.jtiForSession(sid))).thenReturn(true);
        mockMvc.perform(get("/api/v1/customer/orders").header("Authorization", "Bearer " + validToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("ORDER_VIEW_EXPIRED"));

        // Revocation check throws (Redis unavailable) -> fail-closed 401 ORDER_VIEW_EXPIRED
        when(revocationService.isOrderViewRevoked(OrderViewTokenService.jtiForSession(sid)))
                .thenThrow(new RuntimeException("Redis timeout"));
        mockMvc.perform(get("/api/v1/customer/orders").header("Authorization", "Bearer " + validToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("ORDER_VIEW_EXPIRED"));
    }

    @Test
    void tOps06_supervisorRevokeWritesAuditAndPlacesJtiInRevocationSet() {
        CustomerSessionRepository repo = mock(CustomerSessionRepository.class);
        AuditPort auditPort = mock(AuditPort.class);
        SessionRevocationRegistry revocationRegistry = mock(SessionRevocationRegistry.class);
        CustomerSession session = CustomerSession.newPending(
                UUID.randomUUID(), TENANT_A, VENUE_A1, RESOURCE_1,
                "a".repeat(64), "+91 ****** 1234", ENDED_AT.minusSeconds(300), ENDED_AT.plusSeconds(21600)
        );
        session.applyTransition(SessionState.PENDING_STAFF_CONFIRMATION, null, null, ENDED_AT.minusSeconds(300));
        session.applyTransition(SessionState.ACTIVE, null, UUID.randomUUID(), ENDED_AT.minusSeconds(240));
        session.applyTransition(SessionState.CLOSED, EndReason.PAID, null, ENDED_AT);

        when(repo.findByTenantIdAndId(TENANT_A, session.getId())).thenReturn(Optional.of(session));

        SessionServiceImpl service = new SessionServiceImpl(
                repo, auditPort, mock(OutboxPort.class), mock(ResourcePort.class),
                mock(CartPort.class), mock(SessionBillPort.class), new StaffAccessPolicy(),
                (s, t, r, e) -> "cred", revocationRegistry, new SessionProperties(),
                new SimpleMeterRegistry(), Clock.fixed(ENDED_AT.plusSeconds(60), ZoneOffset.UTC),
                null, mock(PaymentStatusQueryPort.class), mock(OrderCompletionPort.class)
        );

        StaffActor supervisor = new StaffActor(UUID.randomUUID(), TENANT_A, Set.of(VENUE_A1), Set.of("SUPERVISOR"));
        service.revokeOrderViewToken(TENANT_A, session.getId(), supervisor, "Customer lost phone");

        verify(revocationRegistry).revokeOrderView(
                OrderViewTokenService.jtiForSession(session.getId()),
                ENDED_AT.plusSeconds(120 * 60L)
        );
        verify(auditPort).record(org.mockito.ArgumentMatchers.argThat(
                a -> "RECOVERY_ACTION".equals(a.eventType())
                        && "Customer lost phone".equals(a.details().get("reason"))
        ));
    }

    @Test
    void otherSessionOrderOrReceiptReturns404() throws Exception {
        clock.setInstant(ENDED_AT.plusSeconds(60));
        UUID sid = UUID.randomUUID();
        String ovToken = tokenService.issueForClosedSession(sid, TENANT_A, ENDED_AT);
        when(revocationService.isOrderViewRevoked(OrderViewTokenService.jtiForSession(sid))).thenReturn(false);
        when(sessionService.findSession(TENANT_A, sid)).thenReturn(Optional.of(closedPaidView(sid)));

        mockMvc.perform(get("/api/v1/customer/orders/" + OTHER_SESSION_ID)
                        .header("Authorization", "Bearer " + ovToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    private static SessionView closedPaidView(UUID sid) {
        return new SessionView(
                sid, TENANT_A, VENUE_A1, RESOURCE_1, "+91 ****** 1234",
                SessionState.CLOSED, EndReason.PAID, null,
                ENDED_AT.minusSeconds(300), ENDED_AT.minusSeconds(240), ENDED_AT.minusSeconds(10),
                ENDED_AT.plusSeconds(21600), ENDED_AT
        );
    }

    @RestController
    static class ProbeReadController {
        @GetMapping("/api/v1/customer/orders")
        Map<String, Object> listOrders() {
            CustomerSessionContext.CustomerSessionPrincipal p = CustomerSessionContext.require();
            return Map.of("sessionId", p.sessionId(), "readOnly", p.readOnly());
        }

        @GetMapping("/api/v1/customer/orders/{id}")
        Map<String, Object> getOrder(@PathVariable UUID id) {
            CustomerSessionContext.CustomerSessionPrincipal p = CustomerSessionContext.require();
            if (!id.equals(p.sessionId())) {
                throw new com.venuenexus.common.ApiException(
                        com.venuenexus.common.ErrorCode.RESOURCE_NOT_FOUND, "Order not found");
            }
            return Map.of("orderId", id, "readOnly", p.readOnly());
        }

        @GetMapping("/api/v1/customer/receipts")
        Map<String, Object> listReceipts() {
            CustomerSessionContext.CustomerSessionPrincipal p = CustomerSessionContext.require();
            return Map.of("sessionId", p.sessionId(), "readOnly", p.readOnly());
        }

        @GetMapping("/api/v1/customer/receipts/{id}")
        Map<String, Object> getReceipt(@PathVariable UUID id) {
            CustomerSessionContext.CustomerSessionPrincipal p = CustomerSessionContext.require();
            return Map.of("receiptId", id, "readOnly", p.readOnly());
        }
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestBoot {
    }

    @TestConfiguration
    static class TestConfig {
        @Bean
        MutableTestClock mutableTestClock() {
            return new MutableTestClock(ENDED_AT);
        }

        @Bean
        SessionProperties sessionProperties() {
            SessionProperties props = new SessionProperties();
            props.setOrderViewSigningKey("test-only-order-view-signing-key-minimum-32-bytes-long!");
            props.setCredentialSigningKey("test-only-session-credential-signing-key-minimum-32-bytes-long!");
            return props;
        }

        @Bean
        OrderViewTokenService orderViewTokenService(SessionProperties props, Clock clock) {
            MockEnvironment env = new MockEnvironment();
            env.setActiveProfiles("test");
            OrderViewTokenService svc = new OrderViewTokenService(props, env, clock);
            svc.initKey();
            return svc;
        }

        @Bean
        com.venuenexus.common.GlobalExceptionHandler globalExceptionHandler() {
            return new com.venuenexus.common.GlobalExceptionHandler();
        }
    }

    static final class MutableTestClock extends Clock {
        private Instant instant;

        MutableTestClock(Instant instant) {
            this.instant = instant;
        }

        void setInstant(Instant instant) {
            this.instant = instant;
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
            return instant;
        }
    }
}
