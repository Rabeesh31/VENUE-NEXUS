-- ============================================================================
-- Flyway Migration V012: Sprint 3 Payment and Webhook
-- Creates: payment, payment_order_link, webhook_event
-- Enforces one open payment (CREATED | PROCESSING) per session and
-- full idempotency on (session_id, idempotency_key) and (provider, provider_event_id).
-- ============================================================================

-- 1. Table: payment
CREATE TABLE payment (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    venue_id UUID NOT NULL REFERENCES location(id) ON DELETE CASCADE,
    session_id UUID NOT NULL REFERENCES customer_session(id) ON DELETE CASCADE,
    provider VARCHAR(16) NOT NULL CHECK (provider IN ('RAZORPAY', 'FAKE', 'OFFLINE')),
    provider_order_id VARCHAR(64),
    provider_payment_id VARCHAR(64),
    amount_paise BIGINT NOT NULL CHECK (amount_paise > 0),
    currency VARCHAR(3) NOT NULL DEFAULT 'INR',
    status VARCHAR(16) NOT NULL DEFAULT 'CREATED' CHECK (
        status IN ('CREATED', 'PROCESSING', 'PAID', 'FAILED', 'CANCELLED')
    ),
    refunded_paise BIGINT NOT NULL DEFAULT 0 CHECK (refunded_paise >= 0),
    method VARCHAR(16) CHECK (method IS NULL OR method IN ('UPI', 'CARD', 'CASH', 'OTHER')),
    offline_reference VARCHAR(80),
    offline_reason VARCHAR(200),
    settled_by UUID REFERENCES app_user(id) ON DELETE SET NULL,
    needs_review BOOLEAN NOT NULL DEFAULT FALSE,
    review_note VARCHAR(200),
    idempotency_key VARCHAR(64) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    checkout_started_at TIMESTAMPTZ,
    status_changed_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    paid_at TIMESTAMPTZ,
    version BIGINT NOT NULL DEFAULT 0 CHECK (version >= 0),
    CONSTRAINT chk_payment_refunded_lte_amount CHECK (refunded_paise <= amount_paise),
    CONSTRAINT uq_payment_session_idempotency UNIQUE (session_id, idempotency_key),
    CONSTRAINT uq_payment_provider_payment_id UNIQUE (provider, provider_payment_id)
);

-- Enforce at most ONE open payment (CREATED or PROCESSING) per session
CREATE UNIQUE INDEX uq_open_payment_per_session
    ON payment (session_id)
    WHERE status IN ('CREATED', 'PROCESSING');

CREATE INDEX idx_payment_venue
    ON payment (tenant_id, venue_id, created_at DESC);
CREATE INDEX idx_payment_tenant_session
    ON payment (tenant_id, session_id);
CREATE INDEX idx_payment_status_needs_review
    ON payment (tenant_id, venue_id, status, needs_review);

-- 2. Table: payment_order_link
-- Allocates a payment's amount across specific unpaid orders oldest-first
CREATE TABLE payment_order_link (
    payment_id UUID NOT NULL REFERENCES payment(id) ON DELETE CASCADE,
    order_id UUID NOT NULL REFERENCES customer_order(id) ON DELETE RESTRICT,
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    amount_paise BIGINT NOT NULL CHECK (amount_paise > 0),
    PRIMARY KEY (payment_id, order_id)
);

CREATE INDEX idx_payment_order_link_tenant_order
    ON payment_order_link (tenant_id, order_id);

-- 3. Table: webhook_event
-- Idempotency and audit table for incoming provider webhooks (no raw card/PII body stored)
CREATE TABLE webhook_event (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    provider VARCHAR(16) NOT NULL CHECK (provider IN ('RAZORPAY', 'FAKE')),
    provider_event_id VARCHAR(80) NOT NULL,
    event_type VARCHAR(60) NOT NULL,
    received_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    processed_at TIMESTAMPTZ,
    outcome VARCHAR(16) NOT NULL DEFAULT 'RECEIVED' CHECK (
        outcome IN ('RECEIVED', 'APPLIED', 'IGNORED', 'FAILED')
    ),
    CONSTRAINT uq_webhook_provider_event_id UNIQUE (provider, provider_event_id)
);

CREATE INDEX idx_webhook_event_received_at
    ON webhook_event (received_at DESC);
