package com.venuenexus.security.rls;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

/**
 * T-RLS-04: Pool size 1, tenant A -> tenant B -> none -> rollback verification on real PostgreSQL 16
 * using a non-owner, NOBYPASSRLS login role in {@code venue_nexus_app}.
 */
@Disabled("Not run: Docker is not available in this environment. Enable when PostgreSQL 16 / Testcontainers is available.")
class TenantContextPostgresTest {

    @Test
    void contextNeverLeaksAcrossPooledConnectionsOrRollback() {
        // Implement with @Container PostgreSQLContainer("postgres:16") and Hikari maximumPoolSize=1
    }
}
