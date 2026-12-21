package com.venuenexus.session.service;

import com.venuenexus.port.AuditPort;
import com.venuenexus.port.OutboxPort;
import com.venuenexus.port.ResourcePort;
import com.venuenexus.security.StaffAccessPolicy;
import com.venuenexus.session.api.SessionState;
import com.venuenexus.session.api.SessionView;
import com.venuenexus.session.api.StaffActor;
import com.venuenexus.session.config.SessionProperties;
import com.venuenexus.session.domain.CustomerSession;
import com.venuenexus.session.domain.InvalidSessionTransitionException;
import com.venuenexus.session.repository.CustomerSessionRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import java.lang.reflect.Field;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class SessionConcurrencyTest {

    @Test
    void twoThreadsConfirmSameSessionExactlyOneWins() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID venueId = UUID.randomUUID();
        UUID resourceId = UUID.randomUUID();
        Instant now = Instant.parse("2026-12-08T10:00:00Z");

        OptimisticLockingInMemoryRepo repo = new OptimisticLockingInMemoryRepo();
        CustomerSession initial = CustomerSession.newPending(
                UUID.randomUUID(),
                tenantId,
                venueId,
                resourceId,
                "a".repeat(64),
                "+91 ****** 3210",
                now,
                now.plusSeconds(3600)
        );
        initial.applyTransition(SessionState.PENDING_STAFF_CONFIRMATION, null, null, now);
        repo.seed(initial);

        List<AuditPort.AuditEntry> audits = new CopyOnWriteArrayList<>();
        List<OutboxPort.OutboxEntry> outboxes = new CopyOnWriteArrayList<>();

        SessionServiceImpl service = new SessionServiceImpl(
                repo,
                audits::add,
                outboxes::add,
                (tid, rid) -> Optional.of(new ResourcePort.ResourceInfo(rid, tid, venueId, "Table 7", ResourcePort.ResourceStatus.AVAILABLE)),
                (tid, sid) -> {},
                sid -> 0L,
                new StaffAccessPolicy(),
                (sid, tid, rid, exp) -> "cred",
                (sid, exp) -> {},
                new SessionProperties(),
                new SimpleMeterRegistry(),
                Clock.fixed(now.plusSeconds(10), ZoneOffset.UTC)
        );

        StaffActor staff1 = new StaffActor(UUID.randomUUID(), tenantId, Set.of(venueId), Set.of("STAFF"));
        StaffActor staff2 = new StaffActor(UUID.randomUUID(), tenantId, Set.of(venueId), Set.of("VENUE_MANAGER"));

        CyclicBarrier barrier = new CyclicBarrier(2);
        AtomicInteger wins = new AtomicInteger();
        AtomicInteger conflicts = new AtomicInteger();

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> f1 = pool.submit(() -> runConfirm(barrier, service, tenantId, initial.getId(), staff1, wins, conflicts));
            Future<?> f2 = pool.submit(() -> runConfirm(barrier, service, tenantId, initial.getId(), staff2, wins, conflicts));
            f1.get(5, TimeUnit.SECONDS);
            f2.get(5, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        assertThat(wins.get()).isEqualTo(1);
        assertThat(conflicts.get()).isEqualTo(1);
        assertThat(audits).hasSize(1);
        assertThat(outboxes).hasSize(1);
        assertThat(repo.findByTenantIdAndId(tenantId, initial.getId()))
                .get()
                .extracting(CustomerSession::getState)
                .isEqualTo(SessionState.ACTIVE);
    }

    private static void runConfirm(
            CyclicBarrier barrier,
            SessionServiceImpl service,
            UUID tenantId,
            UUID sessionId,
            StaffActor actor,
            AtomicInteger wins,
            AtomicInteger conflicts
    ) {
        try {
            barrier.await(3, TimeUnit.SECONDS);
            SessionView view = service.confirm(tenantId, sessionId, actor);
            if (view.state() == SessionState.ACTIVE) {
                wins.incrementAndGet();
            }
        } catch (InvalidSessionTransitionException ex) {
            conflicts.incrementAndGet();
        } catch (Exception ex) {
            throw new RuntimeException(ex);
        }
    }

    private static final class OptimisticLockingInMemoryRepo implements CustomerSessionRepository {

        private record Snapshot(
                UUID id,
                UUID tenantId,
                UUID venueId,
                UUID resourceId,
                String mobileHash,
                String mobileMasked,
                SessionState state,
                UUID confirmedBy,
                Instant createdAt,
                Instant activatedAt,
                Instant lastActivityAt,
                Instant expiresAt,
                Instant endedAt,
                com.venuenexus.session.api.EndReason endReason,
                long version
        ) {
        }

        private final ConcurrentHashMap<UUID, Snapshot> store = new ConcurrentHashMap<>();

        void seed(CustomerSession entity) {
            store.put(entity.getId(), toSnapshot(entity, 0L));
        }

        @Override
        public CustomerSession save(CustomerSession session) {
            return saveAndFlush(session);
        }

        @Override
        public synchronized CustomerSession saveAndFlush(CustomerSession session) {
            Snapshot existing = store.get(session.getId());
            long expectedVersion = session.getVersion() == null ? 0L : session.getVersion();
            if (existing != null && existing.version() != expectedVersion) {
                throw new ObjectOptimisticLockingFailureException(CustomerSession.class, session.getId());
            }
            long nextVersion = existing == null ? 0L : existing.version() + 1L;
            Snapshot updated = toSnapshot(session, nextVersion);
            store.put(session.getId(), updated);
            return hydrate(updated);
        }

        @Override
        public synchronized Optional<CustomerSession> findByTenantIdAndId(UUID tenantId, UUID id) {
            Snapshot snap = store.get(id);
            if (snap == null || !snap.tenantId().equals(tenantId)) {
                return Optional.empty();
            }
            return Optional.of(hydrate(snap));
        }

        @Override
        public synchronized Optional<CustomerSession> lockByTenantIdAndId(UUID tenantId, UUID id) {
            return findByTenantIdAndId(tenantId, id);
        }

        @Override
        public synchronized long countByTenantIdAndVenueIdAndState(UUID tenantId, UUID venueId, SessionState state) {
            return store.values().stream()
                    .filter(s -> s.tenantId().equals(tenantId) && s.venueId().equals(venueId) && s.state() == state)
                    .count();
        }

        @Override
        public synchronized List<CustomerSession> findByTenantIdAndResourceIdAndStateIn(
                UUID tenantId,
                UUID resourceId,
                Collection<SessionState> states
        ) {
            return store.values().stream()
                    .filter(s -> s.tenantId().equals(tenantId)
                            && s.resourceId().equals(resourceId)
                            && states.contains(s.state()))
                    .map(OptimisticLockingInMemoryRepo::hydrate)
                    .toList();
        }

        @Override
        public List<CustomerSession> findByTenantIdAndQrCredentialIdAndStateIn(
                UUID tenantId, UUID qrCredentialId, Collection<SessionState> states) {
            return List.of();
        }

        @Override
        public Page<CustomerSession> findByTenantIdAndStateOrderByCreatedAtAsc(
                UUID tenantId, SessionState state, Pageable pageable) {
            return Page.empty(pageable);
        }

        @Override
        public Page<CustomerSession> findByTenantIdAndVenueIdInAndStateOrderByCreatedAtAsc(
                UUID tenantId, Collection<UUID> venueIds, SessionState state, Pageable pageable) {
            return Page.empty(pageable);
        }

        @Override
        public List<SessionKeyProjection> findExpiredPendingKeys(Instant cutoff, int batchSize) {
            return List.of();
        }

        @Override
        public List<SessionKeyProjection> findExpiredActiveKeys(Instant idleCutoff, Instant now, int batchSize) {
            return List.of();
        }

        private static Snapshot toSnapshot(CustomerSession s, long version) {
            return new Snapshot(
                    s.getId(), s.getTenantId(), s.getVenueId(), s.getResourceId(),
                    s.getMobileHash(), s.getMobileMasked(), s.getState(), s.getConfirmedBy(),
                    s.getCreatedAt(), s.getActivatedAt(), s.getLastActivityAt(),
                    s.getExpiresAt(), s.getEndedAt(), s.getEndReason(), version
            );
        }

        private static CustomerSession hydrate(Snapshot snap) {
            CustomerSession copy = CustomerSession.newPending(
                    snap.id(), snap.tenantId(), snap.venueId(), snap.resourceId(),
                    snap.mobileHash(), snap.mobileMasked(), snap.createdAt(), snap.expiresAt()
            );
            setField(copy, "state", snap.state());
            setField(copy, "confirmedBy", snap.confirmedBy());
            setField(copy, "activatedAt", snap.activatedAt());
            setField(copy, "lastActivityAt", snap.lastActivityAt());
            setField(copy, "endedAt", snap.endedAt());
            setField(copy, "endReason", snap.endReason());
            setField(copy, "version", snap.version());
            return copy;
        }

        private static void setField(Object target, String name, Object value) {
            try {
                Field f = CustomerSession.class.getDeclaredField(name);
                f.setAccessible(true);
                f.set(target, value);
            } catch (ReflectiveOperationException ex) {
                throw new IllegalStateException(ex);
            }
        }
    }
}
