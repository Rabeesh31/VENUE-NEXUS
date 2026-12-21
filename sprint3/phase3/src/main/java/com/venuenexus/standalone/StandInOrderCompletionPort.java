package com.venuenexus.standalone;

import com.venuenexus.port.OrderCompletionPort;

import java.util.UUID;

/**
 * Safe default {@link OrderCompletionPort} when the Order module is not yet wired.
 */
public class StandInOrderCompletionPort implements OrderCompletionPort {

    @Override
    public void completeServedOrders(UUID tenantId, UUID sessionId) {
        // Implemented by Ashwin's OrderCompletionService upon module integration.
    }
}
