package com.venuenexus.otp;

import java.util.UUID;

/**
 * Service result records for OTP request and verify operations.
 */
public final class OtpResults {

    private OtpResults() {
    }

    public record OtpRequestResult(
            UUID challengeId,
            String maskedMobile,
            int resendAfterSeconds,
            int expiresInSeconds
    ) {
    }

    public record OtpVerifyResult(
            String sessionState,
            String sessionToken
    ) {
        @Override
        public String toString() {
            return "OtpVerifyResult[sessionState=" + sessionState + "]";
        }
    }
}
