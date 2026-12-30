package com.venuenexus.security.rls;

import jakarta.persistence.EntityManagerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Configuration
public class RlsConfig {

    @Bean
    @Primary
    public PlatformTransactionManager transactionManager(
            EntityManagerFactory emf,
            @Value("${nexus.rls.enabled:true}") boolean rlsEnabled
    ) {
        return new TenantAwareJpaTransactionManager(emf, rlsEnabled);
    }

    @Bean
    public TransactionTemplate transactionTemplate(PlatformTransactionManager transactionManager) {
        return new TransactionTemplate(transactionManager);
    }
}
