package com.venuenexus.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Typed configuration for customer QR URLs ({@code nexus.qr.*}).
 */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "nexus.qr")
public class QrProperties {

    @NotBlank
    @Pattern(regexp = "^https?://.+", message = "nexus.qr.base-url must be an http(s) URL")
    private String baseUrl = "http://localhost:8080";
}
