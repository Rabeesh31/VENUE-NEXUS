-- ============================================================================
-- Flyway Migration V007: Sprint 2 Customer Session
-- Table: customer_session
-- Supports optimistic locking (version), session lifecycle transitions,
-- tenant/venue/resource scoping, and one-active-session-per-number enforcement.
-- ============================================================================

CREATE TABLE customer_session (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    venue_id UUID NOT NULL REFERENCES location(id) ON DELETE CASCADE,
    resource_id UUID NOT NULL REFERENCES resource(id) ON DELETE CASCADE,
    qr_credential_id UUID REFERENCES qr_credential(id) ON DELETE SET NULL,
    otp_challenge_id UUID REFERENCES otp_challenge(id) ON DELETE SET NULL,
    mobile_hash VARCHAR(64) NOT NULL,
    mobile_enc BYTEA,
    state VARCHAR(32) NOT NULL DEFAULT 'PENDING_STAFF_CONFIRMATION' CHECK (
        state IN (
            'PENDING_OTP',
            'PENDING_STAFF_CONFIRMATION',
            'ACTIVE',
            'ENDED_MANUAL',
            'ENDED_PAID',
            'EXPIRED',
            'REVOKED'
        )
    ),
    confirmed_by UUID REFERENCES app_user(id) ON DELETE SET NULL,
    version BIGINT NOT NULL DEFAULT 0 CHECK (version >= 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    activated_at TIMESTAMPTZ,
    last_activity_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at TIMESTAMPTZ NOT NULL,
    ended_at TIMESTAMPTZ,
    end_reason VARCHAR(24) CHECK (
        end_reason IS NULL OR end_reason IN ('MANUAL', 'PAID', 'IDLE', 'REJECTED', 'REVOKED')
    )
);

-- TRD-required partial unique index: only ONE active/pending-confirmation session per customer mobile per venue
CREATE UNIQUE INDEX uq_active_session_per_number
    ON customer_session (tenant_id, venue_id, mobile_hash)
    WHERE state IN ('PENDING_STAFF_CONFIRMATION', 'ACTIVE');

-- Supporting indexes for staff pending queue, expiry jobs, and QR revocation cascades
CREATE INDEX idx_customer_session_tenant_venue_state
    ON customer_session (tenant_id, venue_id, state);
CREATE INDEX idx_customer_session_resource
    ON customer_session (tenant_id, resource_id);
CREATE INDEX idx_customer_session_qr_credential
    ON customer_session (qr_credential_id);
CREATE INDEX idx_customer_session_expires_at
    ON customer_session (expires_at);
CREATE INDEX idx_customer_session_last_activity
    ON customer_session (last_activity_at)
    WHERE state = 'ACTIVE';
