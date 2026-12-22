package com.venuenexus.sms;

/**
 * Port for delivering transactional SMS OTP messages without logging phone numbers or codes.
 */
public interface SmsSender {

    void send(SmsMessage message);
}
