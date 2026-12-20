package com.venuenexus.support;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.sql.Connection;
import java.sql.Statement;

/**
 * Base class for real PostgreSQL integration tests.
 * Uses embedded PostgreSQL binaries (no Docker daemon required) so Flyway migrations
 * V1–V4 and V005–V010, PostgreSQL partial unique indexes, TEXT[] arrays, BYTEA,
 * JSONB, CHECK constraints, and Hibernate ddl-auto=validate run against real PostgreSQL.
 */
public abstract class AbstractPostgresIntegrationTest {

    protected static final EmbeddedPostgres POSTGRES;
    protected static final String DB_NAME = "venue_nexus_test";

    static {
        try {
            POSTGRES = EmbeddedPostgres.builder().start();
            try (Connection conn = POSTGRES.getPostgresDatabase().getConnection();
                 Statement stmt = conn.createStatement()) {
                stmt.execute("CREATE DATABASE " + DB_NAME);
            }
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed to start EmbeddedPostgres for integration tests", ex);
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
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "5");
        registry.add("spring.datasource.hikari.minimum-idle", () -> "1");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("nexus.seed.demo-catalogue-enabled", () -> "false");
    }
}
