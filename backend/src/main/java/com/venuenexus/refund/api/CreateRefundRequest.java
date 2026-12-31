package com.venuenexus.refund.api;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/**
 * Request to initiate a full or partial refund for a paid online payment.
 */
public record CreateRefundRequest(
        @NotNull UUID paymentId,
        @NotNull @Min(1) Long amountPaise,
        @NotBlank @Size(max = 200) String reason
) {
}
