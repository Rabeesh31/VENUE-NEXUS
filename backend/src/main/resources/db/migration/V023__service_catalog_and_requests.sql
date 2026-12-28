-- ============================================================================
-- Flyway Migration V023: Sprint 4 Service Catalogue, Requests, Availability & Charges
-- Implements TRD §3.2 (listed as V020 in base sequence; numbered V023 after V020)
-- Creates: request_type, service_request, request_history, staff_availability, stay_charge
-- Enables forced RLS, tenant_isolation policies, and least-privilege grants.
-- ============================================================================

-- 1. Table: request_type
CREATE TABLE request_type (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    venue_id UUID NOT NULL REFERENCES location(id) ON DELETE CASCADE,
    code VARCHAR(24) NOT NULL,
    name VARCHAR(60) NOT NULL,
    department VARCHAR(40) NOT NULL,
    sla_minutes INT NOT NULL CHECK (sla_minutes > 0),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    sort_order INT NOT NULL DEFAULT 0,
    CONSTRAINT uq_request_type_venue_code UNIQUE (venue_id, code),
    CONSTRAINT uq_request_type_tenant_venue_id UNIQUE (tenant_id, venue_id, id),
    CONSTRAINT fk_request_type_tenant_venue FOREIGN KEY (tenant_id, venue_id)
        REFERENCES location (tenant_id, id) ON DELETE CASCADE
);

CREATE INDEX idx_request_type_tenant_venue_active
    ON request_type (tenant_id, venue_id, active, sort_order);

-- 2. Table: service_request
CREATE TABLE service_request (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    venue_id UUID NOT NULL REFERENCES location(id) ON DELETE CASCADE,
    session_id UUID NOT NULL REFERENCES customer_session(id) ON DELETE CASCADE,
    stay_id UUID NOT NULL REFERENCES stay(id) ON DELETE CASCADE,
    resource_id UUID NOT NULL REFERENCES resource(id) ON DELETE CASCADE,
    request_type_id UUID NOT NULL REFERENCES request_type(id) ON DELETE RESTRICT,
    note VARCHAR(300),
    status VARCHAR(16) NOT NULL DEFAULT 'NEW' CHECK (
        status IN ('NEW', 'ACCEPTED', 'IN_PROGRESS', 'DONE', 'CONFIRMED', 'REOPENED', 'CANCELLED')
    ),
    priority VARCHAR(8) NOT NULL DEFAULT 'NORMAL' CHECK (priority IN ('NORMAL', 'HIGH')),
    due_at TIMESTAMPTZ NOT NULL,
    sla_breached_at TIMESTAMPTZ,
    escalation_level INT NOT NULL DEFAULT 0 CHECK (escalation_level >= 0),
    assigned_to UUID REFERENCES app_user(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    status_changed_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    done_at TIMESTAMPTZ,
    version BIGINT NOT NULL DEFAULT 0 CHECK (version >= 0),
    idempotency_key VARCHAR(64) NOT NULL,
    CONSTRAINT uq_service_request_session_idempotency UNIQUE (session_id, idempotency_key),
    CONSTRAINT uq_service_request_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT uq_service_request_tenant_stay_id UNIQUE (tenant_id, stay_id, id),
    CONSTRAINT fk_service_request_tenant_venue FOREIGN KEY (tenant_id, venue_id)
        REFERENCES location (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_service_request_tenant_venue_session FOREIGN KEY (tenant_id, venue_id, session_id)
        REFERENCES customer_session (tenant_id, venue_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_service_request_tenant_venue_stay FOREIGN KEY (tenant_id, venue_id, stay_id)
        REFERENCES stay (tenant_id, venue_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_service_request_tenant_venue_resource FOREIGN KEY (tenant_id, venue_id, resource_id)
        REFERENCES resource (tenant_id, location_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_service_request_tenant_venue_type FOREIGN KEY (tenant_id, venue_id, request_type_id)
        REFERENCES request_type (tenant_id, venue_id, id) ON DELETE RESTRICT
);

CREATE INDEX idx_request_queue
    ON service_request (tenant_id, venue_id, status, due_at);

CREATE INDEX idx_service_request_assigned
    ON service_request (tenant_id, assigned_to, status)
    WHERE assigned_to IS NOT NULL;

-- 3. Table: request_history
CREATE TABLE request_history (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    request_id UUID NOT NULL REFERENCES service_request(id) ON DELETE CASCADE,
    from_status VARCHAR(16),
    to_status VARCHAR(16) NOT NULL,
    actor_type VARCHAR(12) NOT NULL CHECK (actor_type IN ('GUEST', 'CUSTOMER', 'STAFF', 'SYSTEM')),
    actor_id UUID,
    reason VARCHAR(200),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_request_history_tenant_request FOREIGN KEY (tenant_id, request_id)
        REFERENCES service_request (tenant_id, id) ON DELETE CASCADE
);

CREATE INDEX idx_request_history_tenant_req
    ON request_history (tenant_id, request_id, created_at);

-- 4. Table: staff_availability
CREATE TABLE staff_availability (
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    on_duty BOOLEAN NOT NULL DEFAULT FALSE,
    changed_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (tenant_id, user_id),
    CONSTRAINT fk_staff_availability_tenant_user FOREIGN KEY (tenant_id, user_id)
        REFERENCES app_user (tenant_id, id) ON DELETE CASCADE
);

-- Ensure staff_department exists (present in Sprint 3 V011, may be absent on develop-integration)
CREATE TABLE IF NOT EXISTS staff_department (
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    department VARCHAR(40) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (tenant_id, user_id, department)
);
CREATE INDEX IF NOT EXISTS idx_staff_department_tenant_dept
    ON staff_department (tenant_id, department);
ALTER TABLE staff_department ENABLE ROW LEVEL SECURITY;
ALTER TABLE staff_department FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS tenant_isolation ON staff_department;
CREATE POLICY tenant_isolation ON staff_department
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid OR NULLIF(current_setting('app.role', true), '') = 'PLATFORM')
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid OR NULLIF(current_setting('app.role', true), '') = 'PLATFORM');
GRANT SELECT, INSERT, UPDATE, DELETE ON staff_department TO venue_nexus_app;
GRANT SELECT ON staff_department TO venue_nexus_readonly, venue_nexus_backup;
GRANT SELECT, INSERT, UPDATE ON staff_department TO venue_nexus_relay;

-- 5. Table: stay_charge (could-have)
CREATE TABLE stay_charge (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    stay_id UUID NOT NULL REFERENCES stay(id) ON DELETE CASCADE,
    request_id UUID REFERENCES service_request(id) ON DELETE SET NULL,
    description VARCHAR(100) NOT NULL,
    amount_paise BIGINT NOT NULL CHECK (amount_paise > 0),
    created_by UUID NOT NULL REFERENCES app_user(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_stay_charge_tenant_stay FOREIGN KEY (tenant_id, stay_id)
        REFERENCES stay (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_stay_charge_tenant_creator FOREIGN KEY (tenant_id, created_by)
        REFERENCES app_user (tenant_id, id) ON DELETE RESTRICT
);

CREATE INDEX idx_stay_charge_tenant_stay
    ON stay_charge (tenant_id, stay_id, created_at);

-- 6. Row-level security & grants for all 5 tables
DO $$
DECLARE
    tbl TEXT;
BEGIN
    FOREACH tbl IN ARRAY ARRAY[
        'request_type', 'service_request', 'request_history', 'staff_availability', 'stay_charge'
    ] LOOP
        EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', tbl);
        EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', tbl);
        EXECUTE format(
            'CREATE POLICY tenant_isolation ON %I ' ||
            'USING (tenant_id = NULLIF(current_setting(''app.tenant_id'', true), '''')::uuid ' ||
            'OR NULLIF(current_setting(''app.role'', true), '''') = ''PLATFORM'') ' ||
            'WITH CHECK (tenant_id = NULLIF(current_setting(''app.tenant_id'', true), '''')::uuid ' ||
            'OR NULLIF(current_setting(''app.role'', true), '''') = ''PLATFORM'')',
            tbl
        );
    END LOOP;
END
$$;

GRANT SELECT, INSERT, UPDATE, DELETE ON request_type, service_request, request_history, staff_availability, stay_charge TO venue_nexus_app;
GRANT SELECT ON request_type, service_request, request_history, staff_availability, stay_charge TO venue_nexus_readonly, venue_nexus_backup;
GRANT SELECT, INSERT, UPDATE ON request_type, service_request, request_history, staff_availability, stay_charge TO venue_nexus_relay;
