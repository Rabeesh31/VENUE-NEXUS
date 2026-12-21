-- STAND-IN: replaced by reconciled V007__customer_session.sql on merge.
-- Aligned with Phase 2 V007 columns while enforcing frozen Phase 3 state/end_reason rules.
-- Do NOT name standalone migrations V005-V010.

CREATE TABLE IF NOT EXISTS customer_session (
    id                UUID PRIMARY KEY,
    tenant_id         UUID NOT NULL,
    venue_id          UUID NOT NULL,
    resource_id       UUID NOT NULL,
    qr_credential_id  UUID,
    otp_challenge_id  UUID,
    mobile_hash       CHAR(64) NOT NULL,
    mobile_masked     VARCHAR(24) NOT NULL,
    state             VARCHAR(32) NOT NULL,
    confirmed_by      UUID,
    created_at        TIMESTAMPTZ NOT NULL,
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    activated_at      TIMESTAMPTZ,
    last_activity_at  TIMESTAMPTZ NOT NULL,
    expires_at        TIMESTAMPTZ NOT NULL,
    ended_at          TIMESTAMPTZ,
    end_reason        VARCHAR(24),
    version           BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT chk_customer_session_state
        CHECK (state IN ('PENDING_STAFF_CONFIRMATION', 'ACTIVE', 'CLOSED')),
    CONSTRAINT chk_customer_session_end_reason
        CHECK (end_reason IS NULL OR end_reason IN ('MANUAL', 'PAID', 'IDLE', 'REJECTED', 'REVOKED'))
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_active_session_per_number
    ON customer_session (tenant_id, venue_id, mobile_hash)
    WHERE state IN ('PENDING_STAFF_CONFIRMATION', 'ACTIVE');

CREATE INDEX IF NOT EXISTS idx_customer_session_pending
    ON customer_session (tenant_id, venue_id, created_at)
    WHERE state = 'PENDING_STAFF_CONFIRMATION';

CREATE INDEX IF NOT EXISTS idx_customer_session_active_activity
    ON customer_session (state, last_activity_at, expires_at)
    WHERE state IN ('PENDING_STAFF_CONFIRMATION', 'ACTIVE');

CREATE INDEX IF NOT EXISTS idx_customer_session_resource_open
    ON customer_session (tenant_id, resource_id)
    WHERE state IN ('PENDING_STAFF_CONFIRMATION', 'ACTIVE');

CREATE INDEX IF NOT EXISTS idx_customer_session_qr_credential
    ON customer_session (tenant_id, qr_credential_id);
