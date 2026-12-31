package com.venuenexus.payment.api;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Computed server-side customer bill breakdown for the active session.
 */
public record BillResponse(
        UUID sessionId,
        String currency,
        long totalPaise,
        long paidPaise,
        long outstandingPaise,
        List<BillOrderLine> orders,
        PaymentResponse openPayment
) {
    public record BillOrderLine(
            UUID orderId,
            int orderNumber,
            long totalPaise,
            long paidPaise,
            long unpaidPaise,
            Instant createdAt
    ) {
    }
}
