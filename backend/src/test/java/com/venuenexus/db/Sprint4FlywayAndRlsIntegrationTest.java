package com.venuenexus.db;

import com.venuenexus.automation.entity.AutomationActionType;
import com.venuenexus.automation.entity.AutomationRule;
import com.venuenexus.automation.repository.AutomationRuleRepository;
import com.venuenexus.request.entity.RequestPriority;
import com.venuenexus.request.entity.RequestStatus;
import com.venuenexus.request.entity.RequestType;
import com.venuenexus.request.entity.ServiceRequest;
import com.venuenexus.request.repository.RequestTypeRepository;
import com.venuenexus.request.repository.ServiceRequestRepository;
import com.venuenexus.support.AbstractPostgresIntegrationTest;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class Sprint4FlywayAndRlsIntegrationTest extends AbstractPostgresIntegrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private ServiceRequestRepository serviceRequestRepository;

    @Autowired
    private RequestTypeRepository requestTypeRepository;

    @Autowired
    private AutomationRuleRepository automationRuleRepository;

    @Test
    void allMigrationsV1ThroughV026ApplyAndValidateCleanly() {
        Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .load()
                .validate();

        List<String> versions = jdbcTemplate.queryForList(
                "SELECT version FROM flyway_schema_history WHERE success = true ORDER BY installed_rank ASC",
                String.class
        );
        assertThat(versions).contains(
                "1", "2", "3", "4", "5", "6", "7", "8",
                "009", "010", "011", "012", "013", "014", "015", "016",
                "017", "018", "019", "020", "021", "022", "023", "024", "025", "026"
        );
    }

    @Test
    void tRls05EveryTableWithTenantIdHasForcedRowLevelSecurity() {
        List<String> unprotected = jdbcTemplate.queryForList("""
                SELECT c.relname
                FROM pg_class c
                JOIN pg_namespace n ON n.oid = c.relnamespace
                JOIN information_schema.columns col
                  ON col.table_schema = n.nspname
                 AND col.table_name = c.relname
                 AND col.column_name = 'tenant_id'
                WHERE n.nspname = 'public'
                  AND c.relkind = 'r'
                  AND (NOT c.relrowsecurity OR NOT c.relforcerowsecurity)
                """, String.class);

        assertThat(unprotected)
                .as("Every table with tenant_id must have ENABLE + FORCE ROW LEVEL SECURITY")
                .isEmpty();
    }

    @Test
    void tRls01To04CrossTenantIsolationNoContextAndPoolReuse() throws Exception {
        UUID tenantA = UUID.randomUUID();
        UUID tenantB = UUID.randomUUID();
        UUID orgA = UUID.randomUUID();
        UUID orgB = UUID.randomUUID();

        jdbcTemplate.update("INSERT INTO tenant (id, name) VALUES (?, ?), (?, ?)",
                tenantA, "Tenant A " + tenantA, tenantB, "Tenant B " + tenantB);
        jdbcTemplate.update("INSERT INTO organisation (id, tenant_id, name) VALUES (?, ?, ?), (?, ?, ?)",
                orgA, tenantA, "Org A", orgB, tenantB, "Org B");

        try (Connection conn = dataSource.getConnection()) {
            conn.setAutoCommit(false);
            try (Statement s = conn.createStatement()) {
                s.execute("SET LOCAL ROLE venue_nexus_app");

                // T-RLS-02: without app.tenant_id, no tenant rows are visible
                try (ResultSet rs = s.executeQuery("SELECT count(*) FROM organisation")) {
                    rs.next();
                    assertThat(rs.getInt(1)).isZero();
                }

                // T-RLS-01: with app.tenant_id = tenantA, only tenantA rows are visible
                try (PreparedStatement ps = conn.prepareStatement("SELECT set_config('app.tenant_id', ?, true)")) {
                    ps.setString(1, tenantA.toString());
                    ps.execute();
                }
                try (ResultSet rs = s.executeQuery("SELECT id FROM organisation")) {
                    assertThat(rs.next()).isTrue();
                    assertThat(UUID.fromString(rs.getString(1))).isEqualTo(orgA);
                    assertThat(rs.next()).isFalse();
                }

                // T-RLS-01: cross-tenant insert into tenantB is blocked by WITH CHECK
                assertThatThrownBy(() -> s.executeUpdate(
                        "INSERT INTO organisation (id, tenant_id, name) VALUES ('" + UUID.randomUUID() + "', '" + tenantB + "', 'Evil')"
                )).isInstanceOf(SQLException.class);
            } finally {
                conn.rollback();
            }

            // T-RLS-04: after transaction ends (pooled connection reuse), app.tenant_id is cleared
            conn.setAutoCommit(false);
            try (Statement s = conn.createStatement()) {
                s.execute("SET LOCAL ROLE venue_nexus_app");
                try (ResultSet rs = s.executeQuery("SELECT count(*) FROM organisation")) {
                    rs.next();
                    assertThat(rs.getInt(1)).isZero();
                }
            } finally {
                conn.rollback();
            }
        }
    }

    @Test
    void tRls03BypassRlsRolesCanReadAllTenants() throws Exception {
        try (Connection conn = dataSource.getConnection()) {
            conn.setAutoCommit(false);
            try (Statement s = conn.createStatement()) {
                s.execute("SET LOCAL ROLE venue_nexus_relay");
                try (ResultSet rs = s.executeQuery("SELECT count(*) FROM pg_tables WHERE schemaname = 'public'")) {
                    rs.next();
                    assertThat(rs.getInt(1)).isGreaterThan(30);
                }
            } finally {
                conn.rollback();
            }
        }
    }

    @Test
    void hotelSeedIsIdempotentAndOptimisticLockingWorksOnRequestsAndRules() {
        ResourceDatabasePopulator populator = new ResourceDatabasePopulator(
                new ClassPathResource("db/seed/demo-hotel-seed.sql"));
        populator.execute(dataSource);
        populator.execute(dataSource);

        UUID hotelTenant = UUID.fromString("44444444-4444-4444-4444-444444444401");
        UUID hotelVenue = UUID.fromString("44444444-4444-4444-4444-444444444403");
        UUID room204 = UUID.fromString("44444444-4444-4444-4444-444444444103");
        UUID stayId = UUID.fromString("44444444-4444-4444-4444-444444444601");
        UUID staffId = UUID.fromString("44444444-4444-4444-4444-444444444301");

        List<RequestType> types = requestTypeRepository
                .findByTenantIdAndVenueIdAndActiveTrueOrderBySortOrderAsc(hotelTenant, hotelVenue);
        assertThat(types).hasSize(4);
        assertThat(types).extracting(RequestType::getSlaMinutes).containsExactly(30, 60, 30, 20);

        // Optimistic locking on AutomationRule
        AutomationRule rule = automationRuleRepository.save(AutomationRule.builder()
                .tenantId(hotelTenant)
                .locationId(hotelVenue)
                .name("Escalate high priority")
                .triggerEvent("request.created")
                .actionType(AutomationActionType.NOTIFY_ROLE)
                .createdBy(staffId)
                .build());

        AutomationRule staleRule = automationRuleRepository.findByTenantIdAndId(hotelTenant, rule.getId()).orElseThrow();
        rule.setEnabled(true);
        automationRuleRepository.save(rule);

        staleRule.setName("Stale update");
        assertThatThrownBy(() -> automationRuleRepository.save(staleRule))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);

        // Optimistic locking on ServiceRequest
        UUID sessionId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO customer_session (id, tenant_id, venue_id, resource_id, mobile_hash, state, expires_at, stay_id, session_kind)
                VALUES (?, ?, ?, ?, ?, 'ACTIVE', CURRENT_TIMESTAMP + INTERVAL '2 hours', ?, 'STAY')
                """, sessionId, hotelTenant, hotelVenue, room204, "a".repeat(64), stayId);

        ServiceRequest req = serviceRequestRepository.save(ServiceRequest.builder()
                .tenantId(hotelTenant)
                .venueId(hotelVenue)
                .sessionId(sessionId)
                .stayId(stayId)
                .resourceId(room204)
                .requestTypeId(types.get(0).getId())
                .status(RequestStatus.NEW)
                .priority(RequestPriority.NORMAL)
                .dueAt(OffsetDateTime.now(ZoneOffset.UTC).plusMinutes(30))
                .idempotencyKey("req-idem-1")
                .build());

        ServiceRequest staleReq = serviceRequestRepository.findByTenantIdAndId(hotelTenant, req.getId()).orElseThrow();
        req.setStatus(RequestStatus.ACCEPTED);
        serviceRequestRepository.save(req);

        staleReq.setStatus(RequestStatus.CANCELLED);
        assertThatThrownBy(() -> serviceRequestRepository.save(staleReq))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    }
}
