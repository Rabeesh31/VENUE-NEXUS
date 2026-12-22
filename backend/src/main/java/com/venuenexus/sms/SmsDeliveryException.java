package com.venuenexus.sms;

/**
 * Thrown when an SMS provider fails to accept an outgoing OTP message. Never embeds phone numbers or OTP codes.
 */
public class SmsDeliveryException extends RuntimeException {

    public SmsDeliveryException(String message) {
        super(message);
    }
}
