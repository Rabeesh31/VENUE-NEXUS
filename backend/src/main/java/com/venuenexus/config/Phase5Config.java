package com.venuenexus.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Registers typed Phase 5 configuration properties.
 */
@Configuration
@EnableConfigurationProperties({
        OtpProperties.class,
        QrProperties.class,
        ScanContextProperties.class,
        SmsProperties.class,
        StorageProperties.class,
        RedisKeyProperties.class,
        ClientProperties.class
})
public class Phase5Config {
}
