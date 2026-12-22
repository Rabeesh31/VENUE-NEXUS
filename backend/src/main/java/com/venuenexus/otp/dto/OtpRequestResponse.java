package com.venuenexus.otp.dto;

import java.util.UUID;

/**
 * Response returned when an OTP SMS has been accepted for delivery.
 */
public record OtpRequestResponse(
        UUID challengeId,
        String maskedMobile,
        int resendAfterSeconds,
        int expiresInSeconds
) {
}
