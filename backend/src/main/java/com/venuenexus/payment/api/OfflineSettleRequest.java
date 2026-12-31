package com.venuenexus.payment.api;

import com.venuenexus.payment.entity.PaymentMethod;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Staff offline settlement request for a session.
 */
public record OfflineSettleRequest(
        @NotNull PaymentMethod method,
        @NotBlank @Size(max = 80) String reference,
        @NotBlank @Size(max = 200) String reason
) {
}
