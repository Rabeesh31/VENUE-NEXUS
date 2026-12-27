package com.venuenexus.sms;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Local/test SMS sender storing the latest message in memory only; unavailable in production and demo profiles.
 * Never logs OTP codes or mobile numbers.
 */
@Component
@Profile("(local | test) & !demo")
@ConditionalOnProperty(prefix = "nexus.sms", name = "provider", havingValue = "mock")
public class MockSmsSender implements SmsSender {

    private final Map<String, String> latestByNumber = new ConcurrentHashMap<>();

    @Override
    public void send(SmsMessage message) {
        latestByNumber.put(message.toE164(), message.body());
    }

    public String latestFor(String e164) {
        return latestByNumber.get(e164);
    }

    public void clear() {
        latestByNumber.clear();
    }
}
