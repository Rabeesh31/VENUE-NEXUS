package com.venuenexus.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Typed configuration for client IP/device extraction behind Kong ({@code nexus.client.*}).
 */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "nexus.client")
public class ClientProperties {

    private boolean trustForwardedFor = false;
}
