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
import static org.assertj.core.api.Assertions.catchThrowable;

@SpringBootTest
class FlywayMigrationIntegrationTest extends AbstractPostgresIntegrationTest {

    @Autowired
    private Flyway flyway;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private MeterRegistry meterRegistry;

    @Test
    void allMigrationsV1ThroughV019ApplyCleanlyAndValidateWithZeroChecksumErrors() {
        flyway.validate();

        List<String> versions = jdbcTemplate.queryForList(
                "SELECT version FROM flyway_schema_history WHERE success = true ORDER BY installed_rank ASC",
                String.class
        );
        assertThat(versions).containsExactly(
                "1", "2", "3", "4",
                "005", "006", "007", "008", "009", "010",
                "011", "012", "013", "014", "015", "016", "017", "018", "019"
        );

        List<String> locationColumns = jdbcTemplate.queryForList(
                "SELECT column_name FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'location'",
                String.class
        );
        assertThat(locationColumns).contains("location_code");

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
                "customer_order", "order_item",
                "order_status_history", "department_ticket", "ticket_item", "staff_department",
                "payment", "payment_order_link", "webhook_event",
                "refund", "receipt_counter", "receipt",
                "reconciliation_run", "notification", "notification_read",
                "location_setting", "feature_flag", "ai_suggestion",
                "stock_level"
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

            Flyway sprint1Flyway = Flyway.configure()
                    .dataSource(jdbcUrl, "postgres", "postgres")
                    .locations("classpath:db/migration")
                    .target("4")
                    .load();
            sprint1Flyway.migrate();

            JdbcTemplate isolatedJdbc = new JdbcTemplate(isolatedPg.getDatabase("postgres", "sprint1_upgrade_test"));
            UUID tenantId = UUID.randomUUID();
            UUID orgId = UUID.randomUUID();
            UUID locId = UUID.randomUUID();
            UUID resId = UUID.randomUUID();

            isolatedJdbc.update("INSERT INTO tenant (id, name, status) VALUES (?, 'Sprint 1 Existing Tenant', 'ACTIVE')", tenantId);
            isolatedJdbc.update("INSERT INTO organisation (id, tenant_id, name, status) VALUES (?, ?, 'Sprint 1 Org', 'ACTIVE')", orgId, tenantId);
            isolatedJdbc.update("INSERT INTO location (id, tenant_id, organisation_id, name, timezone, currency) VALUES (?, ?, ?, 'Sprint 1 Venue', 'Asia/Kolkata', 'INR')", locId, tenantId, orgId);
            isolatedJdbc.update("INSERT INTO resource (id, tenant_id, location_id, resource_code, display_name, resource_type) VALUES (?, ?, ?, 'T-01', 'Table 1', 'TABLE')", resId, tenantId, locId);

            Flyway sprint2Flyway = Flyway.configure()
                    .dataSource(jdbcUrl, "postgres", "postgres")
                    .locations("classpath:db/migration")
                    .target("10")
                    .load();
            var result = sprint2Flyway.migrate();
            assertThat(result.migrationsExecuted).isEqualTo(6);
            sprint2Flyway.validate();

            String tenantName = isolatedJdbc.queryForObject("SELECT name FROM tenant WHERE id = ?", String.class, tenantId);
            String resourceCode = isolatedJdbc.queryForObject("SELECT resource_code FROM resource WHERE id = ?", String.class, resId);
            assertThat(tenantName).isEqualTo("Sprint 1 Existing Tenant");
            assertThat(resourceCode).isEqualTo("T-01");
        }
    }

    @Test
    void sprint3MigrationsApplyIncrementallyOnExistingSprint2DatabaseWithoutDataLoss() throws Exception {
        try (EmbeddedPostgres isolatedPg = EmbeddedPostgres.builder().start()) {
            try (Connection conn = isolatedPg.getPostgresDatabase().getConnection();
                 Statement stmt = conn.createStatement()) {
                stmt.execute("CREATE DATABASE sprint2_upgrade_test");
            }
            String jdbcUrl = isolatedPg.getJdbcUrl("postgres", "sprint2_upgrade_test");

            // Step 1: Apply Sprint 1 + Sprint 2 migrations (V1..V010)
            Flyway sprint2Flyway = Flyway.configure()
                    .dataSource(jdbcUrl, "postgres", "postgres")
                    .locations("classpath:db/migration")
                    .target("10")
                    .load();
            sprint2Flyway.migrate();

            JdbcTemplate isolatedJdbc = new JdbcTemplate(isolatedPg.getDatabase("postgres", "sprint2_upgrade_test"));
            UUID tenantId = UUID.randomUUID();
            UUID orgId = UUID.randomUUID();
            UUID locId = UUID.randomUUID();
            UUID resId = UUID.randomUUID();
            UUID sessionId = UUID.randomUUID();
            UUID orderId = UUID.randomUUID();

            isolatedJdbc.update("INSERT INTO tenant (id, name, status) VALUES (?, 'Sprint 2 Existing Tenant', 'ACTIVE')", tenantId);
            isolatedJdbc.update("INSERT INTO organisation (id, tenant_id, name, status) VALUES (?, ?, 'Sprint 2 Org', 'ACTIVE')", orgId, tenantId);
            isolatedJdbc.update("INSERT INTO location (id, tenant_id, organisation_id, name, timezone, currency) VALUES (?, ?, ?, 'Sprint 2 Venue', 'Asia/Kolkata', 'INR')", locId, tenantId, orgId);
            isolatedJdbc.update("INSERT INTO resource (id, tenant_id, location_id, resource_code, display_name, resource_type) VALUES (?, ?, ?, 'T-07', 'Table 7', 'TABLE')", resId, tenantId, locId);
            isolatedJdbc.update("""
                    INSERT INTO customer_session (id, tenant_id, venue_id, resource_id, mobile_hash, state, last_activity_at, expires_at)
                    VALUES (?, ?, ?, ?, 'hash000000000000000000000000000000000000000000000000000000000001', 'ACTIVE', NOW(), NOW() + interval '6 hours')
                    """, sessionId, tenantId, locId, resId);
            isolatedJdbc.update("""
                    INSERT INTO customer_order (id, tenant_id, venue_id, session_id, order_number, status, total_paise, currency, idempotency_key)
                    VALUES (?, ?, ?, ?, 'ORD-0001', 'IN_PREPARATION', 48000, 'INR', 'idem-s2-existing')
                    """, orderId, tenantId, locId, sessionId);

            // Step 2: Apply the existing Sprint 3 migrations without modifying them.
            Flyway sprint3Flyway = Flyway.configure()
                    .dataSource(jdbcUrl, "postgres", "postgres")
                    .locations("classpath:db/migration")
                    .target("17")
                    .load();
            var result = sprint3Flyway.migrate();
            assertThat(result.migrationsExecuted).isEqualTo(7);
            sprint3Flyway.validate();

            isolatedJdbc.update("""
                    INSERT INTO order_status_history (tenant_id, order_id, from_status, to_status, actor_type)
                    VALUES (?, ?, 'IN_PREPARATION', 'READY', 'SYSTEM')
                    """, tenantId, orderId);

            // V018 and V019 are forward-only; they normalize legacy values and enforce scoped relationships.
            Flyway remediationFlyway = Flyway.configure()
                    .dataSource(jdbcUrl, "postgres", "postgres")
                    .locations("classpath:db/migration")
                    .load();
            var remediationResult = remediationFlyway.migrate();
            assertThat(remediationResult.migrationsExecuted).isEqualTo(2);
            remediationFlyway.validate();

            // Verify existing Sprint 2 order data is preserved with normalized status.
            Long version = isolatedJdbc.queryForObject("SELECT version FROM customer_order WHERE id = ?", Long.class, orderId);
            String orderNo = isolatedJdbc.queryForObject("SELECT order_number FROM customer_order WHERE id = ?", String.class, orderId);
            String orderStatus = isolatedJdbc.queryForObject("SELECT status FROM customer_order WHERE id = ?", String.class, orderId);
            String historyFromStatus = isolatedJdbc.queryForObject(
                    "SELECT from_status FROM order_status_history WHERE order_id = ?", String.class, orderId);
            Boolean locationCodeIsNull = isolatedJdbc.queryForObject(
                    "SELECT location_code IS NULL FROM location WHERE id = ?", Boolean.class, locId);
            assertThat(version).isZero();
            assertThat(orderNo).isEqualTo("ORD-0001");
            assertThat(orderStatus).isEqualTo("PREPARING");
            assertThat(historyFromStatus).isEqualTo("PREPARING");
            assertThat(locationCodeIsNull).isTrue();
        }
    }

    @Test
    void nestedSpacePreflightAbortsWithoutChangingExistingRows() throws Exception {
        try (EmbeddedPostgres isolatedPg = EmbeddedPostgres.builder().start()) {
            try (Connection conn = isolatedPg.getPostgresDatabase().getConnection();
                 Statement stmt = conn.createStatement()) {
                stmt.execute("CREATE DATABASE space_preflight_test");
            }
            String jdbcUrl = isolatedPg.getJdbcUrl("postgres", "space_preflight_test");
            Flyway throughV17 = Flyway.configure()
                    .dataSource(jdbcUrl, "postgres", "postgres")
                    .locations("classpath:db/migration")
                    .target("17")
                    .load();
            throughV17.migrate();

            JdbcTemplate isolatedJdbc = new JdbcTemplate(
                    isolatedPg.getDatabase("postgres", "space_preflight_test"));
            UUID tenantId = UUID.randomUUID();
            UUID orgId = UUID.randomUUID();
            UUID parentLocationId = UUID.randomUUID();
            UUID childLocationId = UUID.randomUUID();
            UUID parentSpaceId = UUID.randomUUID();
            UUID childSpaceId = UUID.randomUUID();
            isolatedJdbc.update(
                    "INSERT INTO tenant (id, name, status) VALUES (?, 'Space Preflight Tenant', 'ACTIVE')",
                    tenantId);
            isolatedJdbc.update(
                    "INSERT INTO organisation (id, tenant_id, name, status) VALUES (?, ?, 'Space Preflight Org', 'ACTIVE')",
                    orgId, tenantId);
            isolatedJdbc.update("""
                    INSERT INTO location (id, tenant_id, organisation_id, name, timezone, currency)
                    VALUES (?, ?, ?, 'Parent Venue', 'Asia/Kolkata', 'INR'),
                           (?, ?, ?, 'Child Venue', 'Asia/Kolkata', 'INR')
                    """, parentLocationId, tenantId, orgId, childLocationId, tenantId, orgId);
            isolatedJdbc.update("""
                    INSERT INTO space (id, tenant_id, location_id, space_type, name)
                    VALUES (?, ?, ?, 'BUILDING', 'Parent Space')
                    """, parentSpaceId, tenantId, parentLocationId);
            isolatedJdbc.update("""
                    INSERT INTO space (id, tenant_id, location_id, parent_space_id, space_type, name)
                    VALUES (?, ?, ?, ?, 'FLOOR', 'Mismatched Child Space')
                    """, childSpaceId, tenantId, childLocationId, parentSpaceId);

            Flyway throughV19 = Flyway.configure()
                    .dataSource(jdbcUrl, "postgres", "postgres")
                    .locations("classpath:db/migration")
                    .load();
            Throwable migrationFailure = catchThrowable(throughV19::migrate);

            assertThat(migrationFailure).isNotNull();
            assertThat(isolatedJdbc.queryForObject(
                    "SELECT COUNT(*) FROM space WHERE id IN (?, ?)", Integer.class,
                    parentSpaceId, childSpaceId)).isEqualTo(2);
            assertThat(isolatedJdbc.queryForObject("""
                    SELECT COUNT(*) FROM flyway_schema_history
                    WHERE version = '019' AND success = TRUE
                    """, Integer.class)).isZero();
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
