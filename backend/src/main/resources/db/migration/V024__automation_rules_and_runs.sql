-- ============================================================================
-- Flyway Migration V024: Sprint 4 Automation Rules and Runs
-- Implements TRD §3.3 (listed as V021 in base sequence; numbered V024 after V020)
-- Creates: automation_rule, automation_run
-- Enables forced RLS, tenant_isolation policies, and least-privilege grants.
-- ============================================================================

-- 1. Table: automation_rule
CREATE TABLE automation_rule (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    location_id UUID NOT NULL REFERENCES location(id) ON DELETE CASCADE,
    name VARCHAR(80) NOT NULL,
    trigger_event VARCHAR(40) NOT NULL CHECK (
        trigger_event IN ('order.placed', 'ticket.late', 'payment.failed', 'request.created', 'request.sla_breached')
    ),
    condition_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    action_type VARCHAR(20) NOT NULL CHECK (
        action_type IN ('NOTIFY_ROLE', 'SET_PRIORITY', 'ASSIGN_DEPARTMENT', 'ESCALATE')
    ),
    action_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    enabled BOOLEAN NOT NULL DEFAULT FALSE,
    created_by UUID NOT NULL REFERENCES app_user(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0 CHECK (version >= 0),
    CONSTRAINT uq_automation_rule_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT fk_automation_rule_tenant_location FOREIGN KEY (tenant_id, location_id)
        REFERENCES location (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_automation_rule_tenant_creator FOREIGN KEY (tenant_id, created_by)
        REFERENCES app_user (tenant_id, id) ON DELETE RESTRICT
);

CREATE INDEX idx_automation_rule_tenant_loc_trigger
    ON automation_rule (tenant_id, location_id, trigger_event, enabled);

-- 2. Table: automation_run
CREATE TABLE automation_run (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    rule_id UUID NOT NULL REFERENCES automation_rule(id) ON DELETE CASCADE,
    source_event_id VARCHAR(80) NOT NULL,
    outcome VARCHAR(12) NOT NULL CHECK (outcome IN ('MATCHED', 'SKIPPED', 'FAILED', 'DRY_RUN')),
    detail VARCHAR(200),
    ran_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_automation_run_rule_event UNIQUE (rule_id, source_event_id),
    CONSTRAINT fk_automation_run_tenant_rule FOREIGN KEY (tenant_id, rule_id)
        REFERENCES automation_rule (tenant_id, id) ON DELETE CASCADE
);

CREATE INDEX idx_automation_run_tenant_rule_ran
    ON automation_run (tenant_id, rule_id, ran_at DESC);

-- 3. Row-level security & grants
ALTER TABLE automation_rule ENABLE ROW LEVEL SECURITY;
ALTER TABLE automation_rule FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON automation_rule
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid OR NULLIF(current_setting('app.role', true), '') = 'PLATFORM')
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid OR NULLIF(current_setting('app.role', true), '') = 'PLATFORM');

ALTER TABLE automation_run ENABLE ROW LEVEL SECURITY;
ALTER TABLE automation_run FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON automation_run
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid OR NULLIF(current_setting('app.role', true), '') = 'PLATFORM')
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid OR NULLIF(current_setting('app.role', true), '') = 'PLATFORM');

GRANT SELECT, INSERT, UPDATE, DELETE ON automation_rule, automation_run TO venue_nexus_app;
GRANT SELECT ON automation_rule, automation_run TO venue_nexus_readonly, venue_nexus_backup;
GRANT SELECT, INSERT, UPDATE ON automation_rule, automation_run TO venue_nexus_relay;
