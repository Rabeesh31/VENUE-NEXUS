-- ============================================================================
-- Flyway Migration V005: Sprint 2 QR Credential
-- Table: qr_credential
-- Supports issuing, resolving, revoking, and reissuing resource QR tokens.
-- Stores ONLY SHA-256 token hashes (never raw QR tokens).
-- ============================================================================

CREATE TABLE qr_credential (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    resource_id UUID NOT NULL REFERENCES resource(id) ON DELETE CASCADE,
    token_hash VARCHAR(64) NOT NULL,
    version INT NOT NULL DEFAULT 1 CHECK (version > 0),
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'REVOKED')),
    issued_by_user_id UUID REFERENCES app_user(id) ON DELETE SET NULL,
    issued_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    revoked_at TIMESTAMPTZ,
    revocation_reason VARCHAR(255),
    replaced_by_credential_id UUID REFERENCES qr_credential(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_qr_credential_token_hash UNIQUE (token_hash),
    CONSTRAINT chk_qr_credential_revoked_timestamp CHECK (
        (status = 'ACTIVE' AND revoked_at IS NULL) OR
        (status = 'REVOKED' AND revoked_at IS NOT NULL)
    )
);

-- TRD-required index on (tenant_id, resource_id)
CREATE INDEX idx_qr_resource ON qr_credential (tenant_id, resource_id);

-- Enforce at most one ACTIVE QR credential per resource while preserving history
CREATE UNIQUE INDEX uq_qr_credential_single_active_resource
    ON qr_credential (resource_id)
    WHERE status = 'ACTIVE';
