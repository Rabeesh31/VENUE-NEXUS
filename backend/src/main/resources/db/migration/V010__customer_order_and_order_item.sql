-- ============================================================================
-- Flyway Migration V010: Sprint 2 Customer Order and Order Items
-- Tables: customer_order, order_item
-- Enforces idempotency via UNIQUE (session_id, idempotency_key) and snapshots
-- item names and unit prices so later menu edits never alter historical orders.
-- ============================================================================

CREATE TABLE customer_order (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    venue_id UUID NOT NULL REFERENCES location(id) ON DELETE CASCADE,
    session_id UUID NOT NULL REFERENCES customer_session(id) ON DELETE CASCADE,
    order_number VARCHAR(32),
    status VARCHAR(24) NOT NULL DEFAULT 'PLACED' CHECK (
        status IN (
            'PLACED',
            'ACCEPTED',
            'IN_PREPARATION',
            'READY',
            'SERVED',
            'COMPLETED',
            'CANCELLED'
        )
    ),
    total_paise BIGINT NOT NULL CHECK (total_paise >= 0),
    currency VARCHAR(3) NOT NULL DEFAULT 'INR',
    idempotency_key VARCHAR(64) NOT NULL,
    placed_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_customer_order_session_idempotency UNIQUE (session_id, idempotency_key)
);

CREATE INDEX idx_customer_order_tenant_venue_placed
    ON customer_order (tenant_id, venue_id, placed_at DESC);
CREATE INDEX idx_customer_order_tenant_session
    ON customer_order (tenant_id, session_id);
CREATE INDEX idx_customer_order_tenant_status
    ON customer_order (tenant_id, status);

CREATE TABLE order_item (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    order_id UUID NOT NULL REFERENCES customer_order(id) ON DELETE CASCADE,
    menu_item_id UUID NOT NULL REFERENCES menu_item(id) ON DELETE RESTRICT,
    name_snapshot VARCHAR(120) NOT NULL,
    unit_price_paise BIGINT NOT NULL CHECK (unit_price_paise >= 0),
    quantity INT NOT NULL CHECK (quantity > 0),
    line_total_paise BIGINT NOT NULL CHECK (line_total_paise >= 0),
    department_snapshot VARCHAR(40),
    notes VARCHAR(200),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_order_item_order_id
    ON order_item (order_id);
CREATE INDEX idx_order_item_tenant_order
    ON order_item (tenant_id, order_id);
CREATE INDEX idx_order_item_menu_item
    ON order_item (menu_item_id);
