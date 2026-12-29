-- ============================================================================
-- Flyway Migration V014: Sprint 3 Reconciliation and Staff Notifications
-- Creates: reconciliation_run, notification, notification_read
-- ============================================================================

-- 1. Table: reconciliation_run
CREATE TABLE reconciliation_run (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    run_date DATE NOT NULL,
    status VARCHAR(12) NOT NULL DEFAULT 'RUNNING' CHECK (status IN ('RUNNING', 'OK', 'MISMATCH', 'FAILED')),
    checked_count INT NOT NULL DEFAULT 0 CHECK (checked_count >= 0),
    mismatch_count INT NOT NULL DEFAULT 0 CHECK (mismatch_count >= 0),
    details JSONB NOT NULL DEFAULT '[]'::jsonb,
    started_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    finished_at TIMESTAMPTZ,
    CONSTRAINT uq_reconciliation_tenant_date UNIQUE (tenant_id, run_date)
);

CREATE INDEX idx_reconciliation_tenant_started
    ON reconciliation_run (tenant_id, started_at DESC);

-- 2. Table: notification
-- Idempotent consumer target via unique source_event_id; contains table/order labels only (no PII)
CREATE TABLE notification (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    venue_id UUID NOT NULL REFERENCES location(id) ON DELETE CASCADE,
    audience VARCHAR(64) NOT NULL,
    kind VARCHAR(24) NOT NULL CHECK (
        kind IN ('NEW_ORDER', 'TICKET_READY', 'PAYMENT_FAILED', 'REFUND_PENDING', 'NEEDS_REVIEW')
    ),
    ref_id UUID NOT NULL,
    text VARCHAR(160) NOT NULL,
    source_event_id VARCHAR(80) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_notification_source_event_id UNIQUE (source_event_id)
);

CREATE INDEX idx_notification_tenant_venue_created
    ON notification (tenant_id, venue_id, created_at DESC);

-- 3. Table: notification_read
CREATE TABLE notification_read (
    notification_id UUID NOT NULL REFERENCES notification(id) ON DELETE CASCADE,
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    read_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (notification_id, user_id)
);

CREATE INDEX idx_notification_read_tenant_user
    ON notification_read (tenant_id, user_id);
