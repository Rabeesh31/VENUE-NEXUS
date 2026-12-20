package com.venuenexus.standalone;

import com.venuenexus.port.PaymentStatusQueryPort;

import java.util.UUID;

/**
 * Safe default {@link PaymentStatusQueryPort} when the real payment module is absent.
 * Reports no processing payment by default and refuses ambiguous pre-close checks ({@code UNKNOWN}).
 */
public class StandInPaymentStatusQueryPort implements PaymentStatusQueryPort {

    @Override
    public boolean hasProcessingPayment(UUID sessionId) {
        return false;
    }

    @Override
    public BeforeCloseResolution resolveBeforeClose(UUID tenantId, UUID sessionId) {
        return BeforeCloseResolution.UNKNOWN;
    }
}
