-- ============================================================================
-- Flyway Migration V009: Sprint 2 Server-Side Cart
-- Tables: server_side_cart, cart_item
-- Persists per-session cart items and server-recalculated minor-unit totals.
-- ============================================================================

CREATE TABLE server_side_cart (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    venue_id UUID NOT NULL REFERENCES location(id) ON DELETE CASCADE,
    session_id UUID NOT NULL REFERENCES customer_session(id) ON DELETE CASCADE,
    subtotal_paise BIGINT NOT NULL DEFAULT 0 CHECK (subtotal_paise >= 0),
    currency VARCHAR(3) NOT NULL DEFAULT 'INR',
    version BIGINT NOT NULL DEFAULT 0 CHECK (version >= 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_server_side_cart_session UNIQUE (session_id)
);

CREATE INDEX idx_server_side_cart_tenant_session
    ON server_side_cart (tenant_id, session_id);
CREATE INDEX idx_server_side_cart_tenant_venue
    ON server_side_cart (tenant_id, venue_id);

CREATE TABLE cart_item (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    cart_id UUID NOT NULL REFERENCES server_side_cart(id) ON DELETE CASCADE,
    menu_item_id UUID NOT NULL REFERENCES menu_item(id) ON DELETE RESTRICT,
    quantity INT NOT NULL CHECK (quantity > 0 AND quantity <= 20),
    unit_price_paise BIGINT NOT NULL CHECK (unit_price_paise >= 0),
    line_total_paise BIGINT NOT NULL CHECK (line_total_paise >= 0),
    notes VARCHAR(200),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_cart_item_cart_menu_item UNIQUE (cart_id, menu_item_id)
);

CREATE INDEX idx_cart_item_cart_id
    ON cart_item (cart_id);
CREATE INDEX idx_cart_item_tenant_cart
    ON cart_item (tenant_id, cart_id);
CREATE INDEX idx_cart_item_menu_item
    ON cart_item (menu_item_id);
