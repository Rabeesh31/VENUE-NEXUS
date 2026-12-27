package com.venuenexus.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Typed configuration for Redis key prefixes ({@code nexus.redis.*}).
 */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "nexus.redis")
public class RedisKeyProperties {

    @NotBlank
    @Pattern(regexp = "^[A-Za-z0-9:_-]+$", message = "nexus.redis.key-prefix contains invalid characters")
    private String keyPrefix = "nexus:s2";
}
