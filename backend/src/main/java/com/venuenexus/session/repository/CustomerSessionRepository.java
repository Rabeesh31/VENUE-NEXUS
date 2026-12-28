package com.venuenexus.session.repository;

import com.venuenexus.common.repository.TenantScopedRepository;
import com.venuenexus.session.entity.CustomerSession;
import com.venuenexus.session.entity.SessionState;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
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

    <S extends CustomerSession> S saveAndFlush(S entity);

    Optional<CustomerSession> findByTenantIdAndVenueIdAndId(UUID tenantId, UUID venueId, UUID id);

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
}
