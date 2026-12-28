package com.venuenexus.otp.dto;

/**
 * Response returned after successful OTP verification, carrying the customer session credential.
 */
public record OtpVerifyResponse(
        String sessionState,
        String sessionToken
) {
    @Override
    public String toString() {
        return "OtpVerifyResponse[sessionState=" + sessionState + "]";
    }
}
