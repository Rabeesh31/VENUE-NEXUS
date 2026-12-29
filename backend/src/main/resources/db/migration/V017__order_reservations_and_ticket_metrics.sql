-- Phase 4 additions to the Phase 2 schema. Retain the exact deductions made at acceptance.
CREATE TABLE order_stock_reservation (
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    order_id UUID NOT NULL REFERENCES customer_order(id) ON DELETE CASCADE,
    menu_item_id UUID NOT NULL REFERENCES menu_item(id),
    quantity INTEGER NOT NULL CHECK (quantity > 0),
    PRIMARY KEY (tenant_id, order_id, menu_item_id)
);

ALTER TABLE department_ticket ADD COLUMN late_counted_at TIMESTAMPTZ;
-- Several transitions can share an instant (SERVED and COMPLETED).
ALTER TABLE order_status_history ADD COLUMN change_seq BIGINT GENERATED ALWAYS AS IDENTITY;
CREATE INDEX idx_history_order_sequence ON order_status_history(tenant_id, order_id, change_seq);
