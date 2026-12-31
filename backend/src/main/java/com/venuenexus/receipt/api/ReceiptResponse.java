package com.venuenexus.receipt.api;

import com.venuenexus.receipt.entity.ReceiptKind;

import java.time.Instant;
import java.util.UUID;

/**
 * Customer and staff receipt summary containing a short-lived presigned download URL.
 */
public record ReceiptResponse(
        UUID receiptId,
        String receiptNo,
        ReceiptKind kind,
        UUID sessionId,
        UUID paymentId,
        UUID refundId,
        Instant issuedAt,
        String downloadUrl,
        int expiresInMinutes
) {
}
