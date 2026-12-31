-- ============================================================================
-- Flyway Migration V013: Sprint 3 Refunds and Receipts
-- Creates: refund (first, for FK), receipt_counter, receipt
-- ============================================================================

-- 1. Table: refund
-- Refund requests, approvals, and workflow state. Blocks self-approval via CHECK constraint.
CREATE TABLE refund (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    venue_id UUID NOT NULL REFERENCES location(id) ON DELETE CASCADE,
    payment_id UUID NOT NULL REFERENCES payment(id) ON DELETE RESTRICT,
    amount_paise BIGINT NOT NULL CHECK (amount_paise > 0),
    reason VARCHAR(200) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'REQUESTED' CHECK (
        status IN ('REQUESTED', 'APPROVED', 'REJECTED', 'PROCESSING', 'COMPLETED', 'FAILED')
    ),
    requested_by UUID NOT NULL REFERENCES app_user(id) ON DELETE RESTRICT,
    decided_by UUID REFERENCES app_user(id) ON DELETE SET NULL,
    decision_note VARCHAR(200),
    provider_refund_id VARCHAR(64),
    idempotency_key VARCHAR(64) NOT NULL,
    requested_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    decided_at TIMESTAMPTZ,
    completed_at TIMESTAMPTZ,
    workflow_id VARCHAR(80),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0 CHECK (version >= 0),
    CONSTRAINT uq_refund_idempotency_key UNIQUE (idempotency_key),
    CONSTRAINT chk_refund_no_self_approval CHECK (decided_by IS NULL OR decided_by <> requested_by)
);

CREATE INDEX idx_refund_queue
    ON refund (tenant_id, venue_id, status, requested_at);
CREATE INDEX idx_refund_payment
    ON refund (tenant_id, payment_id);

-- 2. Table: receipt_counter
-- Gap-free per-venue daily receipt sequence counter
CREATE TABLE receipt_counter (
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    venue_id UUID NOT NULL REFERENCES location(id) ON DELETE CASCADE,
    receipt_date DATE NOT NULL,
    last_seq INT NOT NULL DEFAULT 0 CHECK (last_seq >= 0),
    PRIMARY KEY (tenant_id, venue_id, receipt_date)
);

-- 3. Table: receipt
-- Metadata and object storage key for payment and refund PDF receipts
CREATE TABLE receipt (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    venue_id UUID NOT NULL REFERENCES location(id) ON DELETE CASCADE,
    session_id UUID NOT NULL REFERENCES customer_session(id) ON DELETE CASCADE,
    payment_id UUID REFERENCES payment(id) ON DELETE RESTRICT,
    refund_id UUID REFERENCES refund(id) ON DELETE RESTRICT,
    receipt_no VARCHAR(40) NOT NULL,
    kind VARCHAR(8) NOT NULL CHECK (kind IN ('PAYMENT', 'REFUND')),
    object_key VARCHAR(200) NOT NULL,
    issued_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_receipt_no UNIQUE (receipt_no),
    CONSTRAINT chk_receipt_kind_fk CHECK (
        (kind = 'PAYMENT' AND payment_id IS NOT NULL) OR
        (kind = 'REFUND' AND refund_id IS NOT NULL)
    )
);

CREATE INDEX idx_receipt_tenant_session
    ON receipt (tenant_id, session_id, issued_at DESC);
CREATE INDEX idx_receipt_tenant_payment
    ON receipt (tenant_id, payment_id);
