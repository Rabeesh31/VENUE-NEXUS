package com.venuenexus.port;

import java.util.UUID;

/**
 * Port to trigger Ashwin's {@code OrderCompletionService} when a session closes,
 * transitioning {@code SERVED} orders to {@code COMPLETED}.
 */
public interface OrderCompletionPort {

    void completeServedOrders(UUID tenantId, UUID sessionId);
}
