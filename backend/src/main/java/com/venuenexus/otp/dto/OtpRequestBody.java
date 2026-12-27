package com.venuenexus.otp.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request body to initiate an OTP challenge using a signed {@code scanContext}.
 */
public record OtpRequestBody(
        @NotBlank @Size(max = 1024) String scanContext,
        @NotBlank @Size(max = 32) String mobile
) {
    @Override
    public String toString() {
        return "OtpRequestBody[redacted]";
    }
}
