package com.venuenexus.support;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.flywaydb.core.Flyway;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.sql.Connection;
import java.sql.Statement;

/**
 * Base class for real PostgreSQL integration tests using EmbeddedPostgres.
 * Runs Flyway V1-V026, PostgreSQL RLS policies, partial unique indexes,
 * CHECK constraints, and Hibernate ddl-auto=validate against real PostgreSQL.
 */
public abstract class AbstractPostgresIntegrationTest {

    protected static final EmbeddedPostgres POSTGRES;
    protected static final String DB_NAME = "venue_nexus_sprint4_test";

    static {
        try {
            POSTGRES = EmbeddedPostgres.builder().start();
            try (Connection conn = POSTGRES.getPostgresDatabase().getConnection();
                 Statement stmt = conn.createStatement()) {
                stmt.execute("CREATE DATABASE " + DB_NAME);
            }
            Flyway.configure()
                    .dataSource(POSTGRES.getJdbcUrl("postgres", DB_NAME), "postgres", "postgres")
                    .locations("classpath:db/migration")
                    .load()
                    .migrate();
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed to start EmbeddedPostgres", ex);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to initialize test database " + DB_NAME, ex);
        }
    }

    @DynamicPropertySource
    static void configureDatasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> POSTGRES.getJdbcUrl("postgres", DB_NAME));
        registry.add("spring.datasource.username", () -> "postgres");
        registry.add("spring.datasource.password", () -> "postgres");
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.jpa.database-platform", () -> "org.hibernate.dialect.PostgreSQLDialect");
        registry.add("spring.flyway.enabled", () -> "true");
    }
}
