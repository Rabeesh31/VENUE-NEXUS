-- ============================================================================
-- Flyway Migration V016: Sprint 3 Stock Level (Optional Inventory Tracking)
-- Creates: stock_level (absence of a row indicates unlimited stock)
-- ============================================================================

CREATE TABLE stock_level (
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    menu_item_id UUID NOT NULL REFERENCES menu_item(id) ON DELETE CASCADE,
    quantity INT NOT NULL CHECK (quantity >= 0),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (tenant_id, menu_item_id)
);
