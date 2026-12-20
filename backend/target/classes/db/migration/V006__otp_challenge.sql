-- ============================================================================
-- Flyway Migration V006: Sprint 2 OTP Challenge
-- Table: otp_challenge
-- Supports secure SMS OTP challenges without storing plaintext OTPs or
-- plaintext mobile numbers. Lookup uses mobile_hash; recovery/masking uses
-- AES-encrypted mobile_enc.
-- ============================================================================

CREATE TABLE otp_challenge (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    venue_id UUID NOT NULL REFERENCES location(id) ON DELETE CASCADE,
    resource_id UUID NOT NULL REFERENCES resource(id) ON DELETE CASCADE,
    mobile_hash VARCHAR(64) NOT NULL,
    mobile_enc BYTEA NOT NULL,
    otp_hash VARCHAR(64) NOT NULL,
    salt VARCHAR(32) NOT NULL,
    channel VARCHAR(16) NOT NULL DEFAULT 'SMS' CHECK (channel IN ('SMS')),
    status VARCHAR(16) NOT NULL DEFAULT 'SENT' CHECK (status IN ('SENT', 'VERIFIED', 'EXPIRED', 'LOCKED')),
    attempts SMALLINT NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    max_attempts SMALLINT NOT NULL DEFAULT 3 CHECK (max_attempts > 0),
    locked_until TIMESTAMPTZ,
    verified_at TIMESTAMPTZ,
    expires_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_otp_challenge_expiry CHECK (expires_at > created_at)
);

-- TRD-required lookup index for rate limits and recent challenge checks
CREATE INDEX idx_otp_lookup ON otp_challenge (tenant_id, mobile_hash, created_at DESC);

-- Supporting venue/resource and expiry cleanup indexes
CREATE INDEX idx_otp_challenge_tenant_venue ON otp_challenge (tenant_id, venue_id);
CREATE INDEX idx_otp_challenge_resource ON otp_challenge (tenant_id, resource_id);
CREATE INDEX idx_otp_challenge_expires_at ON otp_challenge (expires_at);
