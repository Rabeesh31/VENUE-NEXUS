package com.venuenexus.standalone;

import com.venuenexus.session.config.SessionProperties;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class StandInSchemaAndConfigTest {

    @Test
    void standInMigrationsContainRequiredTablesColumnsAndConstraints() throws IOException {
        ClassPathResource v1 = new ClassPathResource("db/standalone/V001__standin_platform_tables.sql");
        ClassPathResource v2 = new ClassPathResource("db/standalone/V002__standin_customer_session.sql");

        assertThat(v1.exists()).isTrue();
        assertThat(v2.exists()).isTrue();

        String v1Sql = new String(v1.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(v1Sql).contains("CREATE TABLE IF NOT EXISTS tenant")
                .contains("CREATE TABLE IF NOT EXISTS resource")
                .contains("location_id")
                .contains("display_name")
                .contains("CREATE TABLE IF NOT EXISTS audit_log")
                .contains("tenant_sequence")
                .contains("event_detail")
                .contains("CREATE TABLE IF NOT EXISTS outbox_event");

        String v2Sql = new String(v2.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(v2Sql).contains("CREATE TABLE IF NOT EXISTS customer_session")
                .contains("mobile_hash       CHAR(64)")
                .contains("mobile_masked     VARCHAR(24)")
                .contains("confirmed_by      UUID")
                .contains("updated_at        TIMESTAMPTZ")
                .contains("activated_at      TIMESTAMPTZ")
                .contains("last_activity_at  TIMESTAMPTZ")
                .contains("expires_at        TIMESTAMPTZ")
                .contains("ended_at          TIMESTAMPTZ")
                .contains("end_reason        VARCHAR(24)")
                .contains("version           BIGINT")
                .contains("uq_active_session_per_number")
                .contains("'PENDING_STAFF_CONFIRMATION', 'ACTIVE', 'CLOSED'")
                .contains("'MANUAL', 'PAID', 'IDLE', 'REJECTED', 'REVOKED'");
    }

    @Test
    void sessionPropertiesUseExpectedDefaults() {
        SessionProperties props = new SessionProperties();
        assertThat(props.getIdleTimeoutMinutes()).isEqualTo(15);
        assertThat(props.getPendingConfirmationTimeoutMinutes()).isEqualTo(10);
        assertThat(props.getAbsoluteTimeoutHours()).isEqualTo(6);
        assertThat(props.getActivityThrottleSeconds()).isEqualTo(30);
    }
}
