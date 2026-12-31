package com.venuenexus.refund.api;

import com.venuenexus.refund.entity.RefundStatus;

import java.time.Instant;
import java.util.UUID;

/**
 * Refund state view returned by staff refund APIs.
 */
public record RefundResponse(
        UUID refundId,
        UUID tenantId,
        UUID venueId,
        UUID paymentId,
        long amountPaise,
        String reason,
        RefundStatus status,
        UUID requestedBy,
        UUID decidedBy,
        String decisionNote,
        String providerRefundId,
        Instant requestedAt,
        Instant decidedAt,
        Instant completedAt,
        UUID receiptId
) {
}
