package com.venuenexus.session.service;

import com.venuenexus.common.ApiException;
import com.venuenexus.common.ErrorCode;
import com.venuenexus.port.OutboxPort;
import com.venuenexus.port.ResourcePort;
import com.venuenexus.session.api.CreatePendingCommand;
import com.venuenexus.session.api.PendingSession;
import com.venuenexus.session.api.SessionService;
import com.venuenexus.session.api.SessionState;
import com.venuenexus.session.api.StaffActor;
import com.venuenexus.session.repository.CustomerSessionRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
@Import(SessionPostgresIntegrationTest.IntegrationOverrides.class)
class SessionPostgresIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16.4-alpine");

    private static final UUID TENANT_A = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID VENUE_A1 = UUID.fromString("aaaa1111-1111-1111-1111-111111111111");
    private static final UUID RESOURCE_1 = UUID.fromString("cccc1111-1111-1111-1111-111111111111");

    @Autowired
    private SessionService sessionService;
    @Autowired
    private CustomerSessionRepository repository;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private IntegrationOverrides.ControllableOutboxPort controllableOutbox;

    @Test
    void auditOutboxAndSessionStateRollbackAtomicallyTogether() {
        String mobileHash = "b".repeat(64);
        controllableOutbox.failNext.set(true);

        assertThatThrownBy(() -> sessionService.createPending(
                new CreatePendingCommand(TENANT_A, VENUE_A1, RESOURCE_1, mobileHash, "+91 ****** 1111")
        )).isInstanceOf(IllegalStateException.class);

        Integer sessionCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM customer_session WHERE mobile_hash = ?", Integer.class, mobileHash);
        Integer auditCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_log WHERE tenant_id = ?", Integer.class, TENANT_A);
        assertThat(sessionCount).isZero();
        assertThat(auditCount).isZero();
    }

    @Test
    void partialUniqueIndexAndPostgresOptimisticLockingWorkEndToEnd() throws Exception {
        String mobileHash = "c".repeat(64);
        PendingSession created = sessionService.createPending(
                new CreatePendingCommand(TENANT_A, VENUE_A1, RESOURCE_1, mobileHash, "+91 ****** 2222")
        );

        assertThatThrownBy(() -> sessionService.createPending(
                new CreatePendingCommand(TENANT_A, VENUE_A1, RESOURCE_1, mobileHash, "+91 ****** 2222")
        ))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ACTIVE_SESSION_EXISTS);

        StaffActor staff1 = new StaffActor(UUID.randomUUID(), TENANT_A, Set.of(VENUE_A1), Set.of("STAFF"));
        StaffActor staff2 = new StaffActor(UUID.randomUUID(), TENANT_A, Set.of(VENUE_A1), Set.of("VENUE_MANAGER"));
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger wins = new AtomicInteger();
        AtomicInteger conflicts = new AtomicInteger();

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> f1 = pool.submit(() -> {
                ready.countDown();
                start.await();
                try {
                    sessionService.confirm(TENANT_A, created.sessionId(), staff1);
                    wins.incrementAndGet();
                } catch (ApiException ex) {
                    if (ex.getErrorCode() == ErrorCode.INVALID_TRANSITION) {
                        conflicts.incrementAndGet();
                    }
                }
                return null;
            });
            Future<?> f2 = pool.submit(() -> {
                ready.countDown();
                start.await();
                try {
                    sessionService.confirm(TENANT_A, created.sessionId(), staff2);
                    wins.incrementAndGet();
                } catch (ApiException ex) {
                    if (ex.getErrorCode() == ErrorCode.INVALID_TRANSITION) {
                        conflicts.incrementAndGet();
                    }
                }
                return null;
            });
            ready.await();
            start.countDown();
            f1.get();
            f2.get();
        } finally {
            pool.shutdownNow();
        }

        assertThat(wins.get()).isEqualTo(1);
        assertThat(conflicts.get()).isEqualTo(1);
        assertThat(repository.findByTenantIdAndId(TENANT_A, created.sessionId()))
                .get()
                .extracting(s -> s.getState())
                .isEqualTo(SessionState.ACTIVE);
    }

    @TestConfiguration
    static class IntegrationOverrides {

        @Bean
        @Primary
        ResourcePort stubResourcePort() {
            return (tid, rid) -> Optional.of(
                    new ResourcePort.ResourceInfo(rid, tid, VENUE_A1, "Table 7", ResourcePort.ResourceStatus.AVAILABLE)
            );
        }

        @Bean
        @Primary
        ControllableOutboxPort controllableOutboxPort(com.venuenexus.standalone.JdbcOutboxPort delegate) {
            return new ControllableOutboxPort(delegate);
        }

        static class ControllableOutboxPort implements OutboxPort {
            final AtomicBoolean failNext = new AtomicBoolean(false);
            private final com.venuenexus.standalone.JdbcOutboxPort delegate;

            ControllableOutboxPort(com.venuenexus.standalone.JdbcOutboxPort delegate) {
                this.delegate = delegate;
            }

            @Override
            public void append(OutboxPort.OutboxEntry message) {
                if (failNext.getAndSet(false)) {
                    throw new IllegalStateException("Simulated outbox failure");
                }
                delegate.append(message);
            }
        }
    }
}
