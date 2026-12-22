package com.venuenexus.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Typed configuration for OTP generation, verification, and Redis rate limiting ({@code nexus.otp.*}).
 */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "nexus.otp")
public class OtpProperties {

    @Min(4)
    @Max(8)
    private int length = 6;

    @Min(30)
    @Max(900)
    private int ttlSeconds = 300;

    @Min(1)
    @Max(10)
    private int maxAttempts = 3;

    @Min(0)
    @Max(300)
    private int resendCooldownSeconds = 30;

    @Min(1)
    private int maxSendsPerNumberPerHour = 3;

    @Min(1)
    private int maxSendsPerResourcePerHour = 20;

    @Min(1)
    private int maxRequestsPerIpPerMinute = 10;

    @Min(1)
    private int maxRequestsPerDevicePerHour = 10;

    @Min(1)
    private int lockoutMinutes = 15;

    @NotBlank
    @Pattern(regexp = "^[A-Z]{2}$", message = "defaultRegion must be an ISO-3166 alpha-2 country code")
    private String defaultRegion = "IN";

    @NotBlank
    private String brand = "Venue Nexus";
}
