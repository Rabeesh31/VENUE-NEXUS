-- ============================================================================
-- Flyway Migration V026: Sprint 4 Data Retention Settings (Always Applied)
-- Implements TRD §3.4 & S4-D-9/S4-D-12 (numbered V026 after V020)
-- Creates: retention_setting
-- Enables forced RLS, tenant_isolation policy, and least-privilege grants.
-- ============================================================================

CREATE TABLE retention_setting (
    tenant_id UUID PRIMARY KEY REFERENCES tenant(id) ON DELETE CASCADE,
    otp_days INT NOT NULL DEFAULT 7 CHECK (otp_days > 0),
    session_pii_days INT NOT NULL DEFAULT 90 CHECK (session_pii_days > 0),
    feedback_days INT NOT NULL DEFAULT 365 CHECK (feedback_days > 0),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

ALTER TABLE retention_setting ENABLE ROW LEVEL SECURITY;
ALTER TABLE retention_setting FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON retention_setting
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid OR NULLIF(current_setting('app.role', true), '') = 'PLATFORM')
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid OR NULLIF(current_setting('app.role', true), '') = 'PLATFORM');

GRANT SELECT, INSERT, UPDATE, DELETE ON retention_setting TO venue_nexus_app;
GRANT SELECT ON retention_setting TO venue_nexus_readonly, venue_nexus_backup;
GRANT SELECT, INSERT, UPDATE ON retention_setting TO venue_nexus_relay;
