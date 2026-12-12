package com.venuenexus.session.repository;

import com.venuenexus.common.repository.TenantScopedRepository;
import com.venuenexus.session.entity.CustomerSession;
import com.venuenexus.session.entity.SessionState;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

/** Tenant-scoped session operations plus an active bearer-credential lookup. */
@Repository
public interface CustomerSessionRepository extends TenantScopedRepository<CustomerSession, UUID> {

    void flush();

    Optional<CustomerSession> findByIdAndStateAndExpiresAtAfterAndEndedAtIsNull(
            UUID id, SessionState state, OffsetDateTime now);
}
