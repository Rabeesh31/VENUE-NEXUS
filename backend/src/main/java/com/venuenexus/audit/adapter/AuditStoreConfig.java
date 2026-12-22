package com.venuenexus.audit.adapter;

import com.venuenexus.audit.port.AuditLogStore;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Spring configuration providing deterministic AuditLogStore bean resolution.
 * Prefers JdbcAuditLogStore when a JdbcTemplate bean is available; falls back to InMemoryAuditLogStore.
 */
@Configuration
public class AuditStoreConfig {

    @Bean
    @Primary
    @ConditionalOnBean(JdbcTemplate.class)
    public AuditLogStore jdbcAuditLogStore(JdbcTemplate jdbcTemplate) {
        return new JdbcAuditLogStore(jdbcTemplate);
    }

    @Bean
    @ConditionalOnMissingBean(AuditLogStore.class)
    public AuditLogStore inMemoryAuditLogStore() {
        return new InMemoryAuditLogStore();
    }
}
