package com.venuenexus.session.service;

import com.venuenexus.session.entity.CustomerSession;
import com.venuenexus.session.entity.SessionState;

import java.time.OffsetDateTime;
import java.util.UUID;

public record CustomerSessionView(
        UUID id,
        UUID tenantId,
        UUID venueId,
        UUID resourceId,
        SessionState state,
        OffsetDateTime activatedAt,
        OffsetDateTime lastActivityAt,
        OffsetDateTime expiresAt
) {
    public static CustomerSessionView from(CustomerSession session) {
        return new CustomerSessionView(
                session.getId(),
                session.getTenantId(),
                session.getVenueId(),
                session.getResourceId(),
                session.getState(),
                session.getActivatedAt(),
                session.getLastActivityAt(),
                session.getExpiresAt());
    }
}
