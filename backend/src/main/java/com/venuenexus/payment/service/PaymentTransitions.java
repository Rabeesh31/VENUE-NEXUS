package com.venuenexus.payment.service;

import com.venuenexus.payment.entity.PaymentStatus;

/**
 * Validated {@link PaymentStatus} transition matrix matching TR-3-3.
 */
public final class PaymentTransitions {

    private PaymentTransitions() {
    }

    public static boolean isAllowed(PaymentStatus from, PaymentStatus to) {
        if (from == null || to == null) {
            return false;
        }
        return switch (from) {
            case CREATED -> to == PaymentStatus.PROCESSING || to == PaymentStatus.CANCELLED
                    || to == PaymentStatus.FAILED;
            case PROCESSING -> to == PaymentStatus.PAID || to == PaymentStatus.FAILED
                    || to == PaymentStatus.CANCELLED;
            case PAID, FAILED, CANCELLED -> false;
        };
    }
}
