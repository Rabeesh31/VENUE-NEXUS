-- STAND-IN: replaced by team migrations V1, V3, V4 on merge.
-- Aligned with Phase 1/2 column names (resource.location_id/display_name, audit_log, outbox_event).
-- Do NOT name standalone migrations V005-V010.

CREATE TABLE IF NOT EXISTS tenant (
    id         UUID PRIMARY KEY,
    name       VARCHAR(255) NOT NULL,
    status     VARCHAR(50) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_tenant_status CHECK (status IN ('ACTIVE', 'SUSPENDED'))
);

CREATE TABLE IF NOT EXISTS resource (
    id            UUID PRIMARY KEY,
    tenant_id     UUID NOT NULL,
    location_id   UUID NOT NULL,
    resource_code VARCHAR(100) NOT NULL,
    display_name  VARCHAR(255) NOT NULL,
    status        VARCHAR(50) NOT NULL CHECK (status IN ('AVAILABLE', 'OCCUPIED', 'OUT_OF_SERVICE')),
    created_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_resource_tenant_location_code UNIQUE (tenant_id, location_id, resource_code)
);

CREATE INDEX IF NOT EXISTS idx_resource_tenant_location
    ON resource (tenant_id, location_id);

CREATE SEQUENCE IF NOT EXISTS standin_audit_seq START WITH 1 INCREMENT BY 1;

CREATE TABLE IF NOT EXISTS audit_log (
    id                UUID PRIMARY KEY,
    tenant_id         UUID,
    user_id           UUID,
    tenant_sequence   BIGINT NOT NULL,
    event_type        VARCHAR(100) NOT NULL,
    outcome           VARCHAR(50) NOT NULL CHECK (outcome IN ('SUCCESS', 'FAILURE', 'DENIED')),
    trace_id          VARCHAR(64) NOT NULL,
    ip_address_hash   VARCHAR(64),
    event_detail      JSONB NOT NULL,
    previous_row_hash VARCHAR(64),
    current_row_hash  VARCHAR(64) NOT NULL,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_audit_tenant_sequence UNIQUE (tenant_id, tenant_sequence)
);

CREATE INDEX IF NOT EXISTS idx_audit_log_tenant_created
    ON audit_log (tenant_id, created_at DESC);

CREATE TABLE IF NOT EXISTS outbox_event (
    id              UUID PRIMARY KEY,
    tenant_id       UUID NOT NULL,
    location_id     UUID NOT NULL,
    event_type      VARCHAR(100) NOT NULL,
    aggregate_type  VARCHAR(100) NOT NULL,
    aggregate_id    VARCHAR(255) NOT NULL,
    payload         JSONB NOT NULL,
    status          VARCHAR(50) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'PUBLISHED', 'FAILED', 'DEAD_LETTER')),
    attempts        INT NOT NULL DEFAULT 0,
    last_attempt_at TIMESTAMPTZ,
    published_at    TIMESTAMPTZ,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_outbox_event_pending
    ON outbox_event (status, created_at);
