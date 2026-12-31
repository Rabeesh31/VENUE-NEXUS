package com.venuenexus.payment.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Customer payment confirmation payload returned from hosted checkout.
 */
public record ConfirmPaymentRequest(
        @Size(max = 64) String razorpayOrderId,
        @NotBlank @Size(max = 64) String razorpayPaymentId,
        @NotBlank @Size(max = 256) String razorpaySignature
) {
}
