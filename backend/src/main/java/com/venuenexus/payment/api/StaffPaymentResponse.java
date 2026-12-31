package com.venuenexus.payment.api;

import com.venuenexus.payment.entity.PaymentMethod;
import com.venuenexus.payment.entity.PaymentProviderType;
import com.venuenexus.payment.entity.PaymentStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Detailed staff view of a payment including allocated order links and review flags.
 */
public record StaffPaymentResponse(
        UUID paymentId,
        UUID tenantId,
        UUID venueId,
        UUID sessionId,
        PaymentProviderType provider,
        String providerOrderId,
        String providerPaymentId,
        long amountPaise,
        String currency,
        PaymentStatus status,
        long refundedPaise,
        PaymentMethod method,
        boolean needsReview,
        String reviewNote,
        UUID settledBy,
        Instant checkoutStartedAt,
        Instant paidAt,
        Instant createdAt,
        List<OrderAllocationView> allocations
) {
    public record OrderAllocationView(UUID orderId, long amountPaise) {
    }
}
