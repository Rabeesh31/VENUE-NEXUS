package com.venuenexus.sms;

import com.venuenexus.config.OtpProperties;
import com.venuenexus.config.SmsProperties;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * Renders transactional OTP SMS payloads using configured {@code brand}, {@code ttlSeconds},
 * and {@code dltTemplateId}.
 */
@Component
public class SmsMessageFactory {

    private final SmsProperties sms;
    private final OtpProperties otp;

    public SmsMessageFactory(SmsProperties sms, OtpProperties otp) {
        this.sms = Objects.requireNonNull(sms);
        this.otp = Objects.requireNonNull(otp);
    }

    public SmsMessage otpMessage(String toE164, String code) {
        String minutes = String.valueOf(Math.max(1, otp.getTtlSeconds() / 60));
        String body = sms.getTemplateText()
                .replace("{brand}", otp.getBrand())
                .replace("{otp}", code)
                .replace("{minutes}", minutes);
        return new SmsMessage(toE164, body, sms.getDltTemplateId());
    }
}
