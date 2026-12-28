package com.venuenexus.common.logging;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.pattern.CompositeConverter;

import java.util.regex.Pattern;

/**
 * Logback composite converter that masks OTP codes, E.164/10-digit mobile numbers,
 * bearer tokens, session credentials, scanContext values, and signing keys before log output.
 */
public class SensitiveDataMaskingConverter extends CompositeConverter<ILoggingEvent> {

    private static final Pattern BEARER_PATTERN =
            Pattern.compile("(?i)(Bearer\\s+)[A-Za-z0-9\\-._~+/]+=*");
    private static final Pattern KEY_VALUE_SECRET_PATTERN =
            Pattern.compile("(?i)(\"?(?:otp|otpCode|code|password|passwd|secret|token|authorization|credential|scanContext|sessionToken|signingKey|otpPepper|mobileEncKey|apiKey|mobile|phone|phoneNumber)\"?\\s*[:=]\\s*)(\"[^\"]*\"|'[^']*'|[^\\s,;&}\\]]+)");
    private static final Pattern E164_MOBILE_PATTERN =
            Pattern.compile("(?<!\\w)\\+[1-9]\\d{6,14}(?!\\w)");
    private static final Pattern STANDALONE_TEN_DIGIT_MOBILE =
            Pattern.compile("(?<!\\d)[6-9]\\d{9}(?!\\d)");

    @Override
    protected String transform(ILoggingEvent event, String in) {
        return mask(in);
    }

    public static String mask(String input) {
        if (input == null || input.isEmpty()) {
            return input;
        }
        String result = BEARER_PATTERN.matcher(input).replaceAll("$1[REDACTED]");
        result = KEY_VALUE_SECRET_PATTERN.matcher(result).replaceAll("$1[REDACTED]");
        result = E164_MOBILE_PATTERN.matcher(result).replaceAll("[REDACTED_MOBILE]");
        result = STANDALONE_TEN_DIGIT_MOBILE.matcher(result).replaceAll("[REDACTED_MOBILE]");
        return result;
    }
}

