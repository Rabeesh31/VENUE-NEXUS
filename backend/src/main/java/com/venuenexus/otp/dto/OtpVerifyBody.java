package com.venuenexus.otp.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;

/**
 * Request body to verify an OTP code against an active {@code challengeId}.
 */
public record OtpVerifyBody(
        @NotNull UUID challengeId,
        @NotBlank @Pattern(regexp = "\\d{4,9}") String otp
) {
    @Override
    public String toString() {
        return "OtpVerifyBody[redacted]";
    }
}
