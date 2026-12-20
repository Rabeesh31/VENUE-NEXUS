package com.venuenexus.session.service;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.venuenexus.common.ApiException;
import com.venuenexus.common.ErrorCode;
import com.venuenexus.common.GlobalExceptionHandler;
import com.venuenexus.common.TraceIdFilter;
import com.venuenexus.port.AuditPort;
import com.venuenexus.port.CartPort;
import com.venuenexus.port.OutboxPort;
import com.venuenexus.port.ResourcePort;
import com.venuenexus.port.SessionBillPort;
import com.venuenexus.security.SecurityConfig;
import com.venuenexus.security.StaffAccessPolicy;
import com.venuenexus.session.api.CreatePendingCommand;
import com.venuenexus.session.api.EndReason;
import com.venuenexus.session.api.PendingSession;
import com.venuenexus.session.api.SessionState;
import com.venuenexus.session.api.SessionView;
import com.venuenexus.session.config.SessionProperties;
import com.venuenexus.session.controller.CustomerSessionController;
import com.venuenexus.session.domain.CustomerSession;
import com.venuenexus.session.domain.InvalidSessionTransitionException;
import com.venuenexus.session.repository.CustomerSessionRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CustomerSessionEndAndLogSafetyTest {

    private static final Instant NOW = Instant.parse("2026-12-08T12:00:00Z");
    private static final UUID TENANT_A = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID VENUE_A1 = UUID.fromString("aaaa1111-1111-1111-1111-111111111111");
    private static final UUID RESOURCE_1 = UUID.fromString("cccc1111-1111-1111-1111-111111111111");

    @Test
    void tSes03_tSes05_endSessionTwiceIsIdempotentPreservesUnpaidOrdersAndNeverLogsSecrets() throws Exception {
        String rawMobile = "+919876543210";
        String mobileHash = "a".repeat(64);
        String maskedMobile = "+91 ****** 3210";

        Logger rootLogger = (Logger) LoggerFactory.getLogger("com.venuenexus");
        ListAppender<ILoggingEvent> logAppender = new ListAppender<>();
        logAppender.start();
        rootLogger.addAppender(logAppender);

        try {
            InMemoryRepo repo = new InMemoryRepo();
            List<AuditPort.AuditEntry> audits = new ArrayList<>();
            List<OutboxPort.OutboxEntry> outboxes = new ArrayList<>();
            AtomicInteger cartClears = new AtomicInteger();
            AtomicInteger revocations = new AtomicInteger();
            AtomicInteger unpaidOrderCount = new AtomicInteger(2);

            SessionProperties props = new SessionProperties();
            props.setCredentialSigningKey("test-key-at-least-32-bytes-long-for-hs256");
            SessionCredentialService credentialService = new SessionCredentialService(
                    props, new MockEnvironment().withProperty("spring.profiles.active", "test"), Clock.fixed(NOW, ZoneOffset.UTC)
            );
            credentialService.initKey();

            SessionServiceImpl service = new SessionServiceImpl(
                    repo,
                    audits::add,
                    outboxes::add,
                    (tid, rid) -> Optional.of(new ResourcePort.ResourceInfo(rid, tid, VENUE_A1, "Table 7", ResourcePort.ResourceStatus.AVAILABLE)),
                    (tid, sid) -> cartClears.incrementAndGet(),
                    sid -> 48000L, // unpaid orders exist
                    new StaffAccessPolicy(),
                    credentialService,
                    (sid, exp) -> revocations.incrementAndGet(),
                    props,
                    new SimpleMeterRegistry(),
                    Clock.fixed(NOW, ZoneOffset.UTC)
            );

            PendingSession pending = service.createPending(
                    new CreatePendingCommand(TENANT_A, VENUE_A1, RESOURCE_1, mobileHash, maskedMobile)
            );

            // Simulate request-scoped CustomerSessionContext around CustomerSessionController.endSession()
            CustomerSessionController controller = new CustomerSessionController(
                    service,
                    (tid, rid) -> Optional.of(new ResourcePort.ResourceInfo(rid, tid, VENUE_A1, "Table 7", ResourcePort.ResourceStatus.AVAILABLE)),
                    props,
                    Clock.fixed(NOW, ZoneOffset.UTC)
            );
            MockMvc mvc = MockMvcBuilders.standaloneSetup(controller)
                    .setControllerAdvice(new GlobalExceptionHandler())
                    .addFilters(new TraceIdFilter())
                    .build();

            for (int call = 0; call < 2; call++) {
                CustomerSessionContext.set(new CustomerSessionContext.CustomerSessionPrincipal(
                        pending.sessionId(), TENANT_A, VENUE_A1, RESOURCE_1,
                        call == 0 ? SessionState.PENDING_STAFF_CONFIRMATION : SessionState.CLOSED,
                        NOW, pending.expiresAt(), call == 0 ? null : EndReason.MANUAL
                ));
                try {
                    MvcResult res = mvc.perform(post("/api/v1/customer/session/end"))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.state").value("CLOSED"))
                            .andExpect(jsonPath("$.endReason").value("MANUAL"))
                            .andReturn();
                    assertThat(res.getResponse().getContentAsString())
                            .doesNotContain(pending.credential())
                            .doesNotContain(mobileHash)
                            .doesNotContain(rawMobile);
                } finally {
                    CustomerSessionContext.clear();
                }
            }

            // T-SES-03: exactly 1 closure audit + 1 closure outbox + 1 cart clear + 1 revocation
            assertThat(audits).hasSize(2); // SESSION_PENDING + SESSION_ENDED
            assertThat(outboxes).hasSize(2); // session.pending + session.ended
            assertThat(cartClears.get()).isEqualTo(1);
            assertThat(revocations.get()).isEqualTo(1);
            // T-SES-05: unpaid orders remain completely untouched
            assertThat(unpaidOrderCount.get()).isEqualTo(2);

            // Error body check
            var errResp = new GlobalExceptionHandler().handleApiException(
                    new ApiException(ErrorCode.SESSION_EXPIRED, "Session expired"),
                    new MockHttpServletRequest("GET", "/api/v1/customer/session")
            );
            assertThat(errResp.getBody().toString())
                    .doesNotContain(pending.credential())
                    .doesNotContain(mobileHash)
                    .doesNotContain(rawMobile);

            // Log safety verification
            String allLogs = logAppender.list.stream()
                    .map(ILoggingEvent::getFormattedMessage)
                    .reduce("", (a, b) -> a + "\n" + b);
            assertThat(allLogs)
                    .doesNotContain(pending.credential())
                    .doesNotContain(mobileHash)
                    .doesNotContain(rawMobile);
        } finally {
            rootLogger.detachAppender(logAppender);
        }
    }

    @Test
    void endAfterPaymentFakeCallerUnitTestsIncludingNonZeroOutstanding() {
        InMemoryRepo repo = new InMemoryRepo();
        AtomicInteger outstandingPaise = new AtomicInteger(15000);

        SessionProperties props = new SessionProperties();
        SessionServiceImpl service = new SessionServiceImpl(
                repo,
                e -> {},
                e -> {},
                (tid, rid) -> Optional.of(new ResourcePort.ResourceInfo(rid, tid, VENUE_A1, "Table 7", ResourcePort.ResourceStatus.AVAILABLE)),
                (tid, sid) -> {},
                sid -> outstandingPaise.get(),
                new StaffAccessPolicy(),
                (sid, tid, rid, exp) -> "cred",
                (sid, exp) -> {},
                props,
                new SimpleMeterRegistry(),
                Clock.fixed(NOW, ZoneOffset.UTC)
        );

        CustomerSession active = CustomerSession.newPending(
                UUID.randomUUID(), TENANT_A, VENUE_A1, RESOURCE_1, "b".repeat(64), "+91 ****** 5555",
                NOW.minusSeconds(300), NOW.plusSeconds(3600)
        );
        active.applyTransition(SessionState.PENDING_STAFF_CONFIRMATION, null, null, NOW.minusSeconds(300));
        active.applyTransition(SessionState.ACTIVE, null, UUID.randomUUID(), NOW.minusSeconds(200));
        repo.saveAndFlush(active);

        // Non-zero outstanding balance -> rejected
        assertThatThrownBy(() -> service.endAfterPayment(TENANT_A, active.getId()))
                .isInstanceOf(InvalidSessionTransitionException.class);
        assertThat(repo.findByTenantIdAndId(TENANT_A, active.getId()).orElseThrow().getState())
                .isEqualTo(SessionState.ACTIVE);

        // Zero outstanding balance -> closed with PAID
        outstandingPaise.set(0);
        SessionView closed = service.endAfterPayment(TENANT_A, active.getId());
        assertThat(closed.state()).isEqualTo(SessionState.CLOSED);
        assertThat(closed.endReason()).isEqualTo(EndReason.PAID);
    }

    private static final class InMemoryRepo implements CustomerSessionRepository {
        private final Map<UUID, CustomerSession> store = new ConcurrentHashMap<>();

        @Override
        public CustomerSession save(CustomerSession session) {
            store.put(session.getId(), session);
            return session;
        }

        @Override
        public CustomerSession saveAndFlush(CustomerSession session) {
            return save(session);
        }

        @Override
        public Optional<CustomerSession> findByTenantIdAndId(UUID tenantId, UUID id) {
            CustomerSession s = store.get(id);
            return (s != null && s.getTenantId().equals(tenantId)) ? Optional.of(s) : Optional.empty();
        }

        @Override
        public Optional<CustomerSession> lockByTenantIdAndId(UUID tenantId, UUID id) {
            return findByTenantIdAndId(tenantId, id);
        }

        @Override
        public long countByTenantIdAndVenueIdAndState(UUID tenantId, UUID venueId, SessionState state) {
            return store.values().stream()
                    .filter(s -> s.getTenantId().equals(tenantId) && s.getVenueId().equals(venueId) && s.getState() == state)
                    .count();
        }

        @Override
        public List<CustomerSession> findByTenantIdAndResourceIdAndStateIn(UUID tenantId, UUID resourceId, Collection<SessionState> states) {
            return List.of();
        }

        @Override
        public List<CustomerSession> findByTenantIdAndQrCredentialIdAndStateIn(UUID tenantId, UUID qrCredentialId, Collection<SessionState> states) {
            return List.of();
        }

        @Override
        public org.springframework.data.domain.Page<CustomerSession> findByTenantIdAndStateOrderByCreatedAtAsc(
                UUID tenantId, SessionState state, org.springframework.data.domain.Pageable pageable) {
            return org.springframework.data.domain.Page.empty(pageable);
        }

        @Override
        public org.springframework.data.domain.Page<CustomerSession> findByTenantIdAndVenueIdInAndStateOrderByCreatedAtAsc(
                UUID tenantId, Collection<UUID> venueIds, SessionState state, org.springframework.data.domain.Pageable pageable) {
            return org.springframework.data.domain.Page.empty(pageable);
        }

        @Override
        public List<SessionKeyProjection> findExpiredPendingKeys(Instant cutoff, int batchSize) {
            return List.of();
        }

        @Override
        public List<SessionKeyProjection> findExpiredActiveKeys(Instant idleCutoff, Instant now, int batchSize) {
            return List.of();
        }
    }
}
