package com.venuenexus.payment.provider;

import java.time.LocalDate;
import java.util.List;

/**
 * Provider-neutral payment gateway abstraction (TR-3-3). Amounts are always in paise (INR).
 */
public interface PaymentProvider {

    ProviderOrder createOrder(long amountPaise, String receiptRef);

    boolean verifyCheckoutSignature(String orderId, String paymentId, String signature);

    ProviderPayment fetchPayment(String paymentId);

    /** Retrying with the same idempotencyKey must not refund twice. */
    ProviderRefund refund(String paymentId, long amountPaise, String idempotencyKey);

    ProviderRefund fetchRefund(String refundId);

    List<ProviderPayment> fetchPaymentsForDate(LocalDate date);

    record ProviderOrder(String orderId, long amountPaise, String currency) {
    }

    /** status: created, authorized, captured, refunded or failed. */
    record ProviderPayment(
            String paymentId,
            String orderId,
            String status,
            long amountPaise,
            String currency,
            String method
    ) {
    }

    /** status: pending, processed or failed. */
    record ProviderRefund(String refundId, String paymentId, String status, long amountPaise) {
    }

    class ProviderException extends RuntimeException {
        private final boolean retryable;

        public ProviderException(String message, boolean retryable) {
            super(message);
            this.retryable = retryable;
        }

        public boolean isRetryable() {
            return retryable;
        }
    }
}
