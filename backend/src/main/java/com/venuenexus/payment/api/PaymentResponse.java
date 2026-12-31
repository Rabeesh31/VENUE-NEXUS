package com.venuenexus.payment.api;

import com.venuenexus.payment.entity.PaymentMethod;
import com.venuenexus.payment.entity.PaymentProviderType;
import com.venuenexus.payment.entity.PaymentStatus;

import java.time.Instant;
import java.util.UUID;

/**
 * Customer and internal payment snapshot without provider credentials or cardholder PII.
 */
public record PaymentResponse(
        UUID paymentId,
        UUID sessionId,
        UUID venueId,
        PaymentProviderType provider,
        String providerOrderId,
        String providerPaymentId,
        long amountPaise,
        String currency,
        PaymentStatus status,
        long refundedPaise,
        PaymentMethod method,
        boolean needsReview,
        Instant checkoutStartedAt,
        Instant paidAt,
        Instant createdAt,
        UUID receiptId,
        String orderViewToken
) {
}
