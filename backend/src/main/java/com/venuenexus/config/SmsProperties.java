package com.venuenexus.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Typed configuration for SMS OTP delivery ({@code nexus.sms.*}).
 */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "nexus.sms")
public class SmsProperties {

    @NotNull
    private SmsProviderMode provider = SmsProviderMode.PROVIDER;

    private String apiUrl = "";

    private String apiKey = "";

    private String senderId = "";

    private String dltTemplateId = "";

    @NotBlank
    private String templateText = "Your {brand} code is {otp}. It expires in {minutes} minutes. Do not share it.";

    @Min(1)
    @Max(60)
    private int timeoutSeconds = 5;

    @Min(0)
    @Max(3)
    private int maxRetries = 1;

    private boolean mockConsoleEnabled = false;

    public enum SmsProviderMode {
        MOCK,
        PROVIDER
    }

    @Override
    public String toString() {
        return "SmsProperties[provider=" + provider + ", timeoutSeconds=" + timeoutSeconds + ", maxRetries=" + maxRetries + "]";
    }
}
