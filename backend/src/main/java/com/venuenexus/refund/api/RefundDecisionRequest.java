package com.venuenexus.refund.api;

import jakarta.validation.constraints.Size;

/**
 * Optional manager note for approving or rejecting a refund request.
 */
public record RefundDecisionRequest(
        @Size(max = 200) String note
) {
}
