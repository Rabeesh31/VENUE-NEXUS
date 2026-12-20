package com.venuenexus.session.controller;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request body for supervisor session recovery actions requiring a reason.
 */
public record RecoveryReasonRequest(
        @NotBlank(message = "reason must not be blank")
        @Size(max = 200, message = "reason must not exceed 200 characters")
        String reason
) {
}
