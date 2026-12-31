package com.venuenexus.port;

import java.util.UUID;

/**
 * Cross-module port used by {@code PaymentWebhookConsumer} to forward verified refund webhooks
 * into the refund module without cyclic dependencies.
 */
public interface RefundWebhookPort {

    void handleRefundProcessed(UUID tenantId, String providerRefundId, String providerPaymentId);

    void handleRefundFailed(UUID tenantId, String providerRefundId, String providerPaymentId, String failureReason);
}
