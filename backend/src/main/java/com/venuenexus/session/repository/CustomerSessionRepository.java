package com.venuenexus.session.repository;

import com.venuenexus.common.repository.TenantScopedRepository;
import com.venuenexus.session.entity.CustomerSession;
import com.venuenexus.session.entity.SessionState;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Tenant-scoped repository for {@link CustomerSession} lifecycle and scoping queries.
 */
@Repository
public interface CustomerSessionRepository extends TenantScopedRepository<CustomerSession, UUID> {

    void flush();

    <S extends CustomerSession> S saveAndFlush(S entity);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from CustomerSession s where s.tenantId = :tenantId and s.id = :id")
    Optional<CustomerSession> lockByTenantIdAndId(
            @Param("tenantId") UUID tenantId,
            @Param("id") UUID id);

    Optional<CustomerSession> findByTenantIdAndVenueIdAndId(UUID tenantId, UUID venueId, UUID id);

    Optional<CustomerSession> findByIdAndStateAndExpiresAtAfterAndEndedAtIsNull(
            UUID id,
            SessionState state,
            OffsetDateTime now);

    @Query("""
        SELECT s FROM CustomerSession s
        WHERE s.tenantId = :tenantId
          AND s.venueId = :venueId
          AND s.mobileHash = :mobileHash
          AND s.state IN (
              com.venuenexus.session.entity.SessionState.PENDING_STAFF_CONFIRMATION,
              com.venuenexus.session.entity.SessionState.ACTIVE
          )
        """)
    Optional<CustomerSession> findActiveOrPendingByTenantIdAndVenueIdAndMobileHash(
            @Param("tenantId") UUID tenantId,
            @Param("venueId") UUID venueId,
            @Param("mobileHash") String mobileHash);

    List<CustomerSession> findByTenantIdAndVenueIdAndStateOrderByCreatedAtAsc(UUID tenantId, UUID venueId, SessionState state);

    Page<CustomerSession> findByTenantIdAndVenueIdAndState(UUID tenantId, UUID venueId, SessionState state, Pageable pageable);

    List<CustomerSession> findByTenantIdAndQrCredentialIdAndStateIn(UUID tenantId, UUID qrCredentialId, Collection<SessionState> states);

    List<CustomerSession> findByTenantIdAndResourceIdAndStateIn(UUID tenantId, UUID resourceId, Collection<SessionState> states);

    Page<CustomerSession> findByTenantIdAndStateOrderByCreatedAtAsc(UUID tenantId, SessionState state, Pageable pageable);

    Page<CustomerSession> findByTenantIdAndVenueIdInAndStateOrderByCreatedAtAsc(
            UUID tenantId,
            Collection<UUID> venueIds,
            SessionState state,
            Pageable pageable);

    List<CustomerSession> findByTenantIdAndStateAndCreatedAtBefore(UUID tenantId, SessionState state, OffsetDateTime cutoff);

    List<CustomerSession> findByTenantIdAndStateAndLastActivityAtBefore(UUID tenantId, SessionState state, OffsetDateTime cutoff);

    List<CustomerSession> findByTenantIdAndStateInAndExpiresAtBefore(UUID tenantId, Collection<SessionState> states, OffsetDateTime cutoff);

    @Query("""
        SELECT s.id AS id, s.tenantId AS tenantId
        FROM CustomerSession s
        WHERE s.state = com.venuenexus.session.entity.SessionState.PENDING_STAFF_CONFIRMATION
          AND s.createdAt < :cutoff
        ORDER BY s.createdAt ASC
        """)
    List<SessionKeyProjection> findExpiredPendingKeys(
            @Param("cutoff") OffsetDateTime cutoff,
            Pageable pageable);

    @Query("""
        SELECT s.id AS id, s.tenantId AS tenantId
        FROM CustomerSession s
        WHERE s.state = com.venuenexus.session.entity.SessionState.ACTIVE
          AND (s.lastActivityAt < :idleCutoff OR s.expiresAt < :now)
        ORDER BY s.lastActivityAt ASC
        """)
    List<SessionKeyProjection> findExpiredActiveKeys(
            @Param("idleCutoff") OffsetDateTime idleCutoff,
            @Param("now") OffsetDateTime now,
            Pageable pageable);

    interface SessionKeyProjection {
        UUID getId();

        UUID getTenantId();
    }
}
