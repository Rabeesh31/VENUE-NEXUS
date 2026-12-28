package com.venuenexus.otp.service;

import com.google.i18n.phonenumbers.NumberParseException;
import com.google.i18n.phonenumbers.PhoneNumberUtil;
import com.google.i18n.phonenumbers.PhoneNumberUtil.PhoneNumberFormat;
import com.google.i18n.phonenumbers.PhoneNumberUtil.PhoneNumberType;
import com.google.i18n.phonenumbers.Phonenumber.PhoneNumber;
import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.config.OtpProperties;
import java.util.Objects;
import org.springframework.stereotype.Service;

/**
 * Validates and normalizes mobile numbers to E.164 without ever echoing raw input in exceptions.
 */
@Service
public class MobileNumberService {

    private final PhoneNumberUtil util = PhoneNumberUtil.getInstance();
    private final String defaultRegion;

    public MobileNumberService(OtpProperties properties) {
        this.defaultRegion = Objects.requireNonNull(properties, "properties must not be null").getDefaultRegion();
    }

    public String normalize(String raw) {
        if (raw == null || raw.isBlank() || raw.length() > 32 || !raw.matches("[0-9+()\\-\\s.]+")) {
            throw new ApiException(ErrorCode.INVALID_MOBILE);
        }
        try {
            PhoneNumber number = util.parse(raw.trim(), defaultRegion);
            PhoneNumberType type = util.getNumberType(number);
            boolean mobile = type == PhoneNumberType.MOBILE || type == PhoneNumberType.FIXED_LINE_OR_MOBILE;
            if (!util.isValidNumber(number) || !mobile) {
                throw new ApiException(ErrorCode.INVALID_MOBILE);
            }
            return util.format(number, PhoneNumberFormat.E164);
        } catch (NumberParseException ex) {
            throw new ApiException(ErrorCode.INVALID_MOBILE, ErrorCode.INVALID_MOBILE.getDefaultMessage(), ex);
        }
    }
}
