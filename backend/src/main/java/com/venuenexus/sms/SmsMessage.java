package com.venuenexus.sms;

/**
 * Outgoing SMS payload with redacted {@code toString()} so numbers and OTP codes never enter logs.
 */
public record SmsMessage(String toE164, String body, String dltTemplateId) {

    @Override
    public String toString() {
        return "SmsMessage[redacted]";
    }
}
