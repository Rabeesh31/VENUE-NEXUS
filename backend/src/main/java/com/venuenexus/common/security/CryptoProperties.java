package com.venuenexus.common.security;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Configurable security properties for OTP hashing, mobile hashing, and AES-GCM mobile encryption.
 * Secrets MUST be injected via environment variables (OTP_PEPPER, MOBILE_HASH_PEPPER, MOBILE_ENC_KEY)
 * in non-local environments.
 */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "nexus.security")
public class CryptoProperties {

    @NotBlank
    private String otpPepper;

    @NotBlank
    private String mobileHashPepper;

    @NotBlank
    private String mobileEncryptionKey;
}
