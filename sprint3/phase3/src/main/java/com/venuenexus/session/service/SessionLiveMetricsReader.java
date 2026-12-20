package com.venuenexus.session.service;

import com.venuenexus.session.api.SessionState;
import com.venuenexus.session.repository.CustomerSessionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;
import java.util.UUID;

/**
 * Exposes read-only venue session counts from {@code session.service} so external modules
 * (such as {@code ops}) never access {@link CustomerSessionRepository} directly.
 */
@Service
public class SessionLiveMetricsReader {

    private final CustomerSessionRepository repository;

    public SessionLiveMetricsReader(CustomerSessionRepository repository) {
        this.repository = Objects.requireNonNull(repository);
    }

    @Transactional(readOnly = true)
    public SessionCounts countForVenue(UUID tenantId, UUID venueId) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(venueId, "venueId must not be null");
        long active = repository.countByTenantIdAndVenueIdAndState(tenantId, venueId, SessionState.ACTIVE);
        long pending = repository.countByTenantIdAndVenueIdAndState(
                tenantId, venueId, SessionState.PENDING_STAFF_CONFIRMATION);
        return new SessionCounts(active, pending);
    }

    public record SessionCounts(long activeSessions, long pendingConfirmations) {
    }
}
