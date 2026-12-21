package com.venuenexus.session.config;

import com.venuenexus.session.service.SessionCredentialIssuer;
import com.venuenexus.session.service.SessionRevocationRegistry;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.util.UUID;

/**
 * Core session beans and fallback collaborators.
 */
@Configuration
@EnableConfigurationProperties(SessionProperties.class)
public class SessionConfig {

    @Bean
    @ConditionalOnMissingBean
    Clock utcClock() {
        return Clock.systemUTC();
    }

    @Bean
    @ConditionalOnMissingBean
    SessionCredentialIssuer fallbackSessionCredentialIssuer() {
        return (sessionId, tenantId, resourceId, expiresAt) ->
                "stage3-placeholder-" + sessionId + "-" + UUID.randomUUID();
    }

    @Bean
    @ConditionalOnMissingBean
    SessionRevocationRegistry fallbackSessionRevocationRegistry() {
        return (sessionId, expiresAt) -> {
            // Fallback when Redis implementation is absent in minimal slice tests.
        };
    }
}
