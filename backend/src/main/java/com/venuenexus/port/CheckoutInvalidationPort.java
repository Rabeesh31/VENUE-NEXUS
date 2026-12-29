package com.venuenexus.port;

import java.util.UUID;

/**
 * Phase 5 command for BR-S3-03. The caller holds the session lock.
 * Join the current transaction. Cancel any CREATED checkout using PaymentService,
 * with its audit and outbox writes. No open checkout is a no-op. Never cancel a
 * PROCESSING payment. Fail the transaction if the change cannot safely proceed.
 */
@FunctionalInterface
public interface CheckoutInvalidationPort {
    void invalidateCreated(UUID tenantId, UUID sessionId);
}
