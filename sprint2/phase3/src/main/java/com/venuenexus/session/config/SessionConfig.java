package com.venuenexus.session.config;

import com.venuenexus.session.service.SessionCredentialIssuer;
import com.venuenexus.session.service.SessionRevocationRegistry;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.util.UUID;

/**
 * Core session beans and Stage 3 fallback collaborators (replaced in Stage 4).
 */
@Configuration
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
            // Stage 4 wires the Redis revocation set implementation.
        };
    }
}
