-- ============================================================================
-- Flyway Migration V015: Sprint 3 Location Settings, Feature Flags, and AI Log
-- Creates: location_setting, feature_flag, ai_suggestion
-- ============================================================================

-- 1. Table: location_setting
CREATE TABLE location_setting (
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    location_id UUID NOT NULL REFERENCES location(id) ON DELETE CASCADE,
    payment_mode VARCHAR(20) NOT NULL DEFAULT 'PAY_ANY_TIME' CHECK (
        payment_mode IN ('PAY_ANY_TIME', 'PAY_BEFORE_ACCEPT')
    ),
    offline_settlement_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    auto_logout_trigger VARCHAR(24) NOT NULL DEFAULT 'TRANSACTION_COMPLETE' CHECK (
        auto_logout_trigger IN ('TRANSACTION_COMPLETE', 'ORDER_PLACED')
    ),
    refund_window_days INT NOT NULL DEFAULT 7 CHECK (refund_window_days BETWEEN 0 AND 90),
    order_cutoff_rule VARCHAR(24) NOT NULL DEFAULT 'UNTIL_ACCEPTED' CHECK (
        order_cutoff_rule IN ('UNTIL_ACCEPTED', 'UNTIL_PREPARING', 'NONE')
    ),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (tenant_id, location_id)
);

-- 2. Table: feature_flag
-- Default OFF for all AI flags per Sprint 3 TRD
CREATE TABLE feature_flag (
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    location_id UUID NOT NULL REFERENCES location(id) ON DELETE CASCADE,
    flag VARCHAR(40) NOT NULL CHECK (flag IN ('ai.routing', 'ai.recommendations', 'ai.chat')),
    enabled BOOLEAN NOT NULL DEFAULT FALSE,
    changed_by UUID REFERENCES app_user(id) ON DELETE SET NULL,
    changed_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (tenant_id, location_id, flag)
);

-- 3. Table: ai_suggestion
-- Advisory AI suggestions (IDs, department codes, item IDs only; no PII/secrets)
CREATE TABLE ai_suggestion (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    venue_id UUID NOT NULL REFERENCES location(id) ON DELETE CASCADE,
    feature VARCHAR(24) NOT NULL CHECK (feature IN ('ROUTING', 'RECOMMENDATIONS', 'CHAT')),
    subject_id UUID,
    suggestion JSONB NOT NULL,
    accepted BOOLEAN,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_ai_suggestion_tenant_venue_subject
    ON ai_suggestion (tenant_id, venue_id, feature, subject_id, created_at DESC);
