-- ============================================================================
-- Flyway Migration V022: Sprint 4 Resource Types, Stays, and Session Extensions
-- Implements TRD §3.1 (listed as V019 in base sequence; numbered V022 after V020)
-- Creates: resource_type_config, stay
-- Alters: resource (explicit ROOM constraint), location_setting (assignment_rule),
--         customer_session (stay_id, session_kind)
-- Enables forced RLS and tenant_isolation policies on new tenant tables.
-- ============================================================================

-- 1. Day 12 constraint verification: explicitly allow ROOM in resource.resource_type
ALTER TABLE resource DROP CONSTRAINT IF EXISTS chk_resource_type;
ALTER TABLE resource
    ADD CONSTRAINT chk_resource_type CHECK (
        resource_type IN ('TABLE', 'ROOM', 'COUNTER', 'SEAT', 'DESK', 'BED', 'EQUIPMENT', 'OTHER')
    );

-- 2. Table: resource_type_config
CREATE TABLE resource_type_config (
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    resource_type VARCHAR(24) NOT NULL CHECK (
        resource_type IN ('TABLE', 'ROOM', 'COUNTER', 'SEAT', 'DESK', 'BED', 'EQUIPMENT', 'OTHER')
    ),
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    capabilities JSONB NOT NULL DEFAULT '{}'::jsonb,
    PRIMARY KEY (tenant_id, resource_type)
);

-- 3. Table: stay
CREATE TABLE stay (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    venue_id UUID NOT NULL REFERENCES location(id) ON DELETE CASCADE,
    resource_id UUID NOT NULL REFERENCES resource(id) ON DELETE CASCADE,
    guest_name VARCHAR(80) NOT NULL,
    booking_ref VARCHAR(40),
    stay_code_hash CHAR(64) NOT NULL,
    check_in_at TIMESTAMPTZ NOT NULL,
    check_out_at TIMESTAMPTZ NOT NULL,
    status VARCHAR(12) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'ENDED')),
    failed_attempts INT NOT NULL DEFAULT 0 CHECK (failed_attempts >= 0),
    locked_until TIMESTAMPTZ,
    created_by UUID NOT NULL REFERENCES app_user(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    ended_at TIMESTAMPTZ,
    CONSTRAINT chk_stay_dates CHECK (check_out_at > check_in_at),
    CONSTRAINT uq_stay_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT uq_stay_tenant_venue_id UNIQUE (tenant_id, venue_id, id),
    CONSTRAINT fk_stay_tenant_venue FOREIGN KEY (tenant_id, venue_id)
        REFERENCES location (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_stay_tenant_venue_resource FOREIGN KEY (tenant_id, venue_id, resource_id)
        REFERENCES resource (tenant_id, location_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_stay_tenant_creator FOREIGN KEY (tenant_id, created_by)
        REFERENCES app_user (tenant_id, id) ON DELETE RESTRICT
);

CREATE UNIQUE INDEX uq_active_stay_per_room
    ON stay (resource_id)
    WHERE status = 'ACTIVE';

CREATE INDEX idx_stay_tenant_venue_status
    ON stay (tenant_id, venue_id, status, check_out_at);

-- 4. Extend location_setting with assignment_rule
ALTER TABLE location_setting
    ADD COLUMN assignment_rule VARCHAR(12) NOT NULL DEFAULT 'LEAST_LOADED'
        CHECK (assignment_rule IN ('LEAST_LOADED', 'ROUND_ROBIN'));

-- 5. Extend customer_session for hotel STAY sessions while preserving GUEST_TABLE sessions
ALTER TABLE customer_session
    ADD COLUMN stay_id UUID REFERENCES stay(id) ON DELETE RESTRICT,
    ADD COLUMN session_kind VARCHAR(16) NOT NULL DEFAULT 'GUEST_TABLE'
        CHECK (session_kind IN ('GUEST_TABLE', 'STAY'));

ALTER TABLE customer_session
    ADD CONSTRAINT fk_customer_session_tenant_venue_stay
        FOREIGN KEY (tenant_id, venue_id, stay_id)
        REFERENCES stay (tenant_id, venue_id, id) ON DELETE RESTRICT,
    ADD CONSTRAINT chk_customer_session_stay_kind CHECK (
        (session_kind = 'STAY' AND stay_id IS NOT NULL) OR
        (session_kind = 'GUEST_TABLE' AND stay_id IS NULL)
    );

CREATE INDEX idx_customer_session_stay
    ON customer_session (tenant_id, stay_id)
    WHERE stay_id IS NOT NULL;

-- 6. Narrow SECURITY DEFINER lookup for stay verification public route
CREATE OR REPLACE FUNCTION lookup_tenant_by_stay_id(p_stay_id UUID)
RETURNS UUID
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
    SELECT s.tenant_id
    FROM stay s
    WHERE s.id = p_stay_id
    LIMIT 1;
$$;

REVOKE ALL ON FUNCTION lookup_tenant_by_stay_id(UUID) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION lookup_tenant_by_stay_id(UUID) TO venue_nexus_app;

-- 7. Row-level security & grants for new tenant tables
ALTER TABLE resource_type_config ENABLE ROW LEVEL SECURITY;
ALTER TABLE resource_type_config FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON resource_type_config
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid OR NULLIF(current_setting('app.role', true), '') = 'PLATFORM')
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid OR NULLIF(current_setting('app.role', true), '') = 'PLATFORM');

ALTER TABLE stay ENABLE ROW LEVEL SECURITY;
ALTER TABLE stay FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON stay
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid OR NULLIF(current_setting('app.role', true), '') = 'PLATFORM')
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid OR NULLIF(current_setting('app.role', true), '') = 'PLATFORM');

GRANT SELECT, INSERT, UPDATE, DELETE ON resource_type_config, stay TO venue_nexus_app;
GRANT SELECT ON resource_type_config, stay TO venue_nexus_readonly, venue_nexus_backup;
GRANT SELECT, INSERT, UPDATE ON resource_type_config, stay TO venue_nexus_relay;
