package com.venuenexus.port;

import java.util.UUID;

/**
 * Cross-module port allowing payment and refund modules to issue PDF receipts idempotently
 * through the receipt module without introducing package cycles.
 */
public interface ReceiptIssuancePort {

    ReceiptSummary issuePaymentReceipt(UUID tenantId, UUID venueId, UUID sessionId, UUID paymentId);

    ReceiptSummary issueRefundReceipt(UUID tenantId, UUID venueId, UUID sessionId, UUID refundId);

    record ReceiptSummary(
            UUID receiptId,
            String receiptNo,
            String storageBucket,
            String objectKey
    ) {
    }
}
