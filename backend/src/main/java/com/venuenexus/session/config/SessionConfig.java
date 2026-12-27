package com.venuenexus.session.config;

import com.venuenexus.port.CartPort;
import com.venuenexus.port.SessionBillPort;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Registers session configuration properties, UTC clock, and decoupled port fallbacks
 * so {@code session} does not directly depend on {@code cart} or {@code order} packages.
 */
@Configuration
@EnableConfigurationProperties(SessionProperties.class)
public class SessionConfig {

    @Bean
    @ConditionalOnMissingBean(Clock.class)
    Clock utcClock() {
        return Clock.systemUTC();
    }

    @Bean
    @ConditionalOnMissingBean(CartPort.class)
    CartPort fallbackCartPort() {
        return (tenantId, sessionId) -> {
            // No-op until Cart module exposes a CartPort bean.
        };
    }

    @Bean
    @ConditionalOnMissingBean(SessionBillPort.class)
    SessionBillPort fallbackSessionBillPort() {
        return (tenantId, sessionId) -> 0L;
    }
}
