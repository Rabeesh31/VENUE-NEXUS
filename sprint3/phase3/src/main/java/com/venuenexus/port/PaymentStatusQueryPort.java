package com.venuenexus.port;

import java.util.UUID;

/**
 * Query port implemented by the Payment module (Monisha) to expose in-flight processing checks
 * and pre-close provider resolution without leaking payment repositories outside the payment module.
 */
public interface PaymentStatusQueryPort {

    /**
     * Returns {@code true} when the session currently has a payment in {@code PROCESSING} status
     * in PostgreSQL (TR-3-5 / BR-S3-07). {@code CREATED} payments do not block.
     */
    boolean hasProcessingPayment(UUID sessionId);

    /**
     * Consults the payment module/provider before a supervisor manually closes a table with a
     * {@code PROCESSING} payment (TR-3-11, Step 3.5).
     */
    BeforeCloseResolution resolveBeforeClose(UUID tenantId, UUID sessionId);

    enum BeforeCloseResolution {
        /** Provider confirmed payment is NOT captured and payment was moved out of PROCESSING. */
        NOT_CAPTURED,
        /** Payment was captured (or settled); refuse manual supervisor close. */
        CAPTURED,
        /** Provider state unknown or lookup failed; refuse close safely (OPEN_QUESTIONS #9). */
        UNKNOWN
    }
}
