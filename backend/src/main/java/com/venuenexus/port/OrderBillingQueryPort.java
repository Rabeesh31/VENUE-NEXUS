package com.venuenexus.port;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Read port exposing unpaid session orders and itemized receipt lines from the orders module
 * without creating cyclic dependencies into payment or receipt services.
 */
public interface OrderBillingQueryPort {

    List<BillableOrder> findBillableOrders(UUID tenantId, UUID venueId, UUID sessionId);

    List<ReceiptLineItem> findReceiptLineItems(UUID tenantId, UUID paymentId, UUID sessionId);

    record BillableOrder(
            UUID orderId,
            int orderNumber,
            long totalPaise,
            long alreadyPaidPaise,
            long unpaidPaise,
            Instant createdAt
    ) {
    }

    record ReceiptLineItem(
            String name,
            int quantity,
            long unitPricePaise,
            long lineTotalPaise
    ) {
    }
}
