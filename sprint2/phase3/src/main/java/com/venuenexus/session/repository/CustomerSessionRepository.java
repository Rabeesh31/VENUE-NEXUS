package com.venuenexus.session.repository;

import com.venuenexus.session.api.SessionState;
import com.venuenexus.session.domain.CustomerSession;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Tenant-scoped persistence boundary for {@link CustomerSession}.
 *
 * <p>Intentionally extends {@link Repository} instead of {@code JpaRepository} so unscoped
 * {@code findById} / {@code findAll} methods are never exposed.
 */
public interface CustomerSessionRepository extends Repository<CustomerSession, UUID> {

    CustomerSession save(CustomerSession session);

    CustomerSession saveAndFlush(CustomerSession session);

    Optional<CustomerSession> findByTenantIdAndId(UUID tenantId, UUID id);

    List<CustomerSession> findByTenantIdAndResourceIdAndStateIn(
            UUID tenantId,
            UUID resourceId,
            Collection<SessionState> states
    );

    List<CustomerSession> findByTenantIdAndQrCredentialIdAndStateIn(
            UUID tenantId,
            UUID qrCredentialId,
            Collection<SessionState> states
    );

    Page<CustomerSession> findByTenantIdAndStateOrderByCreatedAtAsc(
            UUID tenantId,
            SessionState state,
            Pageable pageable
    );

    Page<CustomerSession> findByTenantIdAndVenueIdInAndStateOrderByCreatedAtAsc(
            UUID tenantId,
            Collection<UUID> venueIds,
            SessionState state,
            Pageable pageable
    );

    @Query(value = """
            SELECT id, tenant_id
            FROM customer_session
            WHERE state = 'PENDING_STAFF_CONFIRMATION'
              AND created_at < :cutoff
            ORDER BY created_at ASC
            LIMIT :batchSize
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<SessionKeyProjection> findExpiredPendingKeys(
            @Param("cutoff") Instant cutoff,
            @Param("batchSize") int batchSize
    );

    @Query(value = """
            SELECT id, tenant_id
            FROM customer_session
            WHERE state = 'ACTIVE'
              AND (last_activity_at < :idleCutoff OR expires_at < :now)
            ORDER BY last_activity_at ASC
            LIMIT :batchSize
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<SessionKeyProjection> findExpiredActiveKeys(
            @Param("idleCutoff") Instant idleCutoff,
            @Param("now") Instant now,
            @Param("batchSize") int batchSize
    );

    interface SessionKeyProjection {
        UUID getId();
        UUID getTenantId();
    }
}
