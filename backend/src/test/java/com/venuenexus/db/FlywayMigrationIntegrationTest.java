package com.venuenexus.db;

import com.venuenexus.support.AbstractPostgresIntegrationTest;
import io.micrometer.core.instrument.MeterRegistry;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Connection;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class FlywayMigrationIntegrationTest extends AbstractPostgresIntegrationTest {

    @Autowired
    private Flyway flyway;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private MeterRegistry meterRegistry;

    @Test
    void allMigrationsV1ThroughV010ApplyCleanlyAndValidateWithZeroChecksumErrors() {
        flyway.validate();

        List<String> versions = jdbcTemplate.queryForList(
                "SELECT version FROM flyway_schema_history WHERE success = true ORDER BY installed_rank ASC",
                String.class
        );
        assertThat(versions).containsExactly("1", "2", "3", "4", "005", "006", "007", "008", "009", "010");

        List<String> tables = jdbcTemplate.queryForList(
                "SELECT tablename FROM pg_tables WHERE schemaname = 'public'",
                String.class
        );
        assertThat(tables).contains(
                "tenant", "organisation", "location", "space", "department",
                "app_user", "refresh_token",
                "resource", "resource_qr",
                "audit_log", "idempotency_record", "outbox_event",
                "qr_credential", "otp_challenge", "customer_session",
                "menu_item", "server_side_cart", "cart_item",
                "customer_order", "order_item"
        );
    }

    @Test
    void sprint2MigrationsApplyIncrementallyOnExistingSprint1DatabaseWithoutDataLoss() throws Exception {
        try (EmbeddedPostgres isolatedPg = EmbeddedPostgres.builder().start()) {
            try (Connection conn = isolatedPg.getPostgresDatabase().getConnection();
                 Statement stmt = conn.createStatement()) {
                stmt.execute("CREATE DATABASE sprint1_upgrade_test");
            }
            String jdbcUrl = isolatedPg.getJdbcUrl("postgres", "sprint1_upgrade_test");

            // Step 1: Apply ONLY Sprint 1 migrations (V1..V4)
            Flyway sprint1Flyway = Flyway.configure()
                    .dataSource(jdbcUrl, "postgres", "postgres")
                    .locations("classpath:db/migration")
                    .target("4")
                    .load();
            sprint1Flyway.migrate();

            // Insert Sprint 1 data into tenant, organisation, location, resource
            JdbcTemplate isolatedJdbc = new JdbcTemplate(isolatedPg.getDatabase("postgres", "sprint1_upgrade_test"));
            UUID tenantId = UUID.randomUUID();
            UUID orgId = UUID.randomUUID();
            UUID locId = UUID.randomUUID();
            UUID resId = UUID.randomUUID();

            isolatedJdbc.update("INSERT INTO tenant (id, name, status) VALUES (?, 'Sprint 1 Existing Tenant', 'ACTIVE')", tenantId);
            isolatedJdbc.update("INSERT INTO organisation (id, tenant_id, name, status) VALUES (?, ?, 'Sprint 1 Org', 'ACTIVE')", orgId, tenantId);
            isolatedJdbc.update("INSERT INTO location (id, tenant_id, organisation_id, name, timezone, currency) VALUES (?, ?, ?, 'Sprint 1 Venue', 'Asia/Kolkata', 'INR')", locId, tenantId, orgId);
            isolatedJdbc.update("INSERT INTO resource (id, tenant_id, location_id, resource_code, display_name, resource_type) VALUES (?, ?, ?, 'T-01', 'Table 1', 'TABLE')", resId, tenantId, locId);

            // Step 2: Upgrade database to Sprint 2 (V005..V010)
            Flyway sprint2Flyway = Flyway.configure()
                    .dataSource(jdbcUrl, "postgres", "postgres")
                    .locations("classpath:db/migration")
                    .load();
            var result = sprint2Flyway.migrate();
            assertThat(result.migrationsExecuted).isEqualTo(6);
            sprint2Flyway.validate();

            // Verify existing Sprint 1 data remains intact
            String tenantName = isolatedJdbc.queryForObject("SELECT name FROM tenant WHERE id = ?", String.class, tenantId);
            String resourceCode = isolatedJdbc.queryForObject("SELECT resource_code FROM resource WHERE id = ?", String.class, resId);
            assertThat(tenantName).isEqualTo("Sprint 1 Existing Tenant");
            assertThat(resourceCode).isEqualTo("T-01");
        }
    }

    @Test
    void hikariConnectionPoolMetricsAreBoundToMicrometer() {
        assertThat(meterRegistry.find("hikaricp.connections").meter()).isNotNull();
        assertThat(meterRegistry.find("hikaricp.connections.active").meter()).isNotNull();
        assertThat(meterRegistry.find("hikaricp.connections.idle").meter()).isNotNull();
        assertThat(meterRegistry.find("hikaricp.connections.max").meter()).isNotNull();
    }
}
