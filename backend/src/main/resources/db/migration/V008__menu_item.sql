-- ============================================================================
-- Flyway Migration V008: Sprint 2 Menu Catalogue
-- Table: menu_item
-- Stores tenant- and venue-scoped menu items with category, department,
-- integer minor-unit pricing (paise), dietary tags, and availability.
-- ============================================================================

CREATE TABLE menu_item (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    venue_id UUID NOT NULL REFERENCES location(id) ON DELETE CASCADE,
    department_id UUID REFERENCES department(id) ON DELETE SET NULL,
    name VARCHAR(120) NOT NULL,
    description VARCHAR(500),
    price_paise BIGINT NOT NULL CHECK (price_paise >= 0),
    currency VARCHAR(3) NOT NULL DEFAULT 'INR',
    category VARCHAR(40) NOT NULL,
    department VARCHAR(40) NOT NULL,
    dietary_tags TEXT[] NOT NULL DEFAULT '{}',
    available BOOLEAN NOT NULL DEFAULT TRUE,
    sort_order INT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_menu_item_tenant_venue_name UNIQUE (tenant_id, venue_id, name)
);

CREATE INDEX idx_menu_item_tenant_venue
    ON menu_item (tenant_id, venue_id);
CREATE INDEX idx_menu_item_tenant_venue_category
    ON menu_item (tenant_id, venue_id, category, available, sort_order);
CREATE INDEX idx_menu_item_department
    ON menu_item (tenant_id, venue_id, department);
CREATE INDEX idx_menu_item_dietary_tags
    ON menu_item USING GIN (dietary_tags);
