-- Additive Phase 3 customer session table. Resource/venue references use the existing V1-V3 model.
CREATE TABLE customer_session (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    venue_id UUID NOT NULL REFERENCES location(id) ON DELETE CASCADE,
    resource_id UUID NOT NULL REFERENCES resource(id) ON DELETE CASCADE,
    otp_challenge_id UUID REFERENCES otp_challenge(id) ON DELETE SET NULL,
    mobile_hash VARCHAR(64) NOT NULL,
    mobile_enc BYTEA,
    state VARCHAR(32) NOT NULL DEFAULT 'PENDING_STAFF_CONFIRMATION' CHECK (
        state IN ('PENDING_OTP', 'PENDING_STAFF_CONFIRMATION', 'ACTIVE', 'ENDED_MANUAL', 'ENDED_PAID', 'EXPIRED', 'REVOKED')
    ),
    confirmed_by UUID REFERENCES app_user(id) ON DELETE SET NULL,
    version BIGINT NOT NULL DEFAULT 0 CHECK (version >= 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    activated_at TIMESTAMPTZ,
    last_activity_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at TIMESTAMPTZ NOT NULL,
    ended_at TIMESTAMPTZ,
    end_reason VARCHAR(24) CHECK (end_reason IS NULL OR end_reason IN ('MANUAL', 'PAID', 'IDLE', 'REJECTED', 'REVOKED'))
);

CREATE UNIQUE INDEX uq_active_session_per_number
    ON customer_session (tenant_id, venue_id, mobile_hash)
    WHERE state IN ('PENDING_STAFF_CONFIRMATION', 'ACTIVE');
CREATE INDEX idx_customer_session_tenant_venue_state ON customer_session (tenant_id, venue_id, state);
CREATE INDEX idx_customer_session_resource ON customer_session (tenant_id, resource_id);
CREATE INDEX idx_customer_session_otp_challenge ON customer_session (otp_challenge_id);
CREATE INDEX idx_customer_session_expires_at ON customer_session (expires_at);
CREATE INDEX idx_customer_session_last_activity ON customer_session (last_activity_at) WHERE state = 'ACTIVE';
