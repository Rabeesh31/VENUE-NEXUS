package com.venuenexus.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Typed configuration for signed short-lived scan context tokens ({@code nexus.security.scan-context-*}).
 * Shares the {@code nexus.security} prefix with {@link com.venuenexus.common.security.CryptoProperties}.
 */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "nexus.security")
public class ScanContextProperties {

    private String scanContextSigningKey = "";

    @Min(30)
    @Max(3600)
    private int scanContextTtlSeconds = 600;

    @Override
    public String toString() {
        return "ScanContextProperties[scanContextTtlSeconds=" + scanContextTtlSeconds + "]";
    }
}
