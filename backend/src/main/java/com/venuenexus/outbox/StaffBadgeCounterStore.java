package com.venuenexus.outbox;

import java.util.UUID;

/**
 * Store abstraction for the idempotent staff pending-confirmation badge projection.
 * Implementations must deduplicate by {@code eventId}, handle out-of-order events safely,
 * and never allow counts to fall below zero.
 */
public interface StaffBadgeCounterStore {

    void recordPending(UUID eventId, UUID tenantId, UUID venueId, UUID sessionId);

    void recordClearedFromPending(UUID eventId, UUID tenantId, UUID venueId, UUID sessionId, boolean decrementIfPending);

    long getPendingCount(UUID tenantId, UUID venueId);
}

