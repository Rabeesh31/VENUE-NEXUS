-- ============================================================================
-- Flyway Migration V011: Sprint 3 Order Workflow and Department Tickets
-- Alters: customer_order (status values, status_changed_at, reasons, version)
-- Creates: order_status_history, department_ticket, ticket_item, staff_department
-- ============================================================================

-- 1. Extend customer_order for Sprint 3 workflow & optimistic locking
ALTER TABLE customer_order
    DROP CONSTRAINT IF EXISTS customer_order_status_check;

ALTER TABLE customer_order
    ADD COLUMN status_changed_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    ADD COLUMN cancel_reason VARCHAR(200),
    ADD COLUMN rejected_reason VARCHAR(200),
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0 CHECK (version >= 0);

ALTER TABLE customer_order
    ADD CONSTRAINT customer_order_status_check CHECK (
        status IN (
            'PLACED',
            'ACCEPTED',
            'PREPARING',
            'IN_PREPARATION',
            'READY',
            'SERVED',
            'COMPLETED',
            'REJECTED',
            'CANCELLED'
        )
    );

-- 2. Table: order_status_history
-- Append-only audit trail of order status transitions
CREATE TABLE order_status_history (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    order_id UUID NOT NULL REFERENCES customer_order(id) ON DELETE CASCADE,
    from_status VARCHAR(24),
    to_status VARCHAR(24) NOT NULL,
    actor_type VARCHAR(12) NOT NULL CHECK (actor_type IN ('CUSTOMER', 'STAFF', 'SYSTEM')),
    actor_id UUID,
    reason VARCHAR(200),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_osh_order
    ON order_status_history (tenant_id, order_id, created_at);

-- 3. Table: department_ticket
-- One ticket per department per accepted order
CREATE TABLE department_ticket (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    venue_id UUID NOT NULL REFERENCES location(id) ON DELETE CASCADE,
    order_id UUID NOT NULL REFERENCES customer_order(id) ON DELETE CASCADE,
    department VARCHAR(40) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'NEW' CHECK (status IN ('NEW', 'PREPARING', 'READY', 'CANCELLED')),
    resource_name VARCHAR(80) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    status_changed_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0 CHECK (version >= 0),
    CONSTRAINT uq_department_ticket_order_dept UNIQUE (order_id, department)
);

CREATE INDEX idx_ticket_queue
    ON department_ticket (tenant_id, venue_id, department, status);
CREATE INDEX idx_ticket_order
    ON department_ticket (tenant_id, order_id);

-- 4. Table: ticket_item
-- Links order items to their department ticket
CREATE TABLE ticket_item (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    ticket_id UUID NOT NULL REFERENCES department_ticket(id) ON DELETE CASCADE,
    order_item_id UUID NOT NULL REFERENCES order_item(id) ON DELETE CASCADE,
    CONSTRAINT uq_ticket_item_ticket_order_item UNIQUE (ticket_id, order_item_id)
);

CREATE INDEX idx_ticket_item_ticket ON ticket_item (ticket_id);
CREATE INDEX idx_ticket_item_tenant_ticket ON ticket_item (tenant_id, ticket_id);

-- 5. Table: staff_department
-- Assigns staff members to departments within a tenant
CREATE TABLE staff_department (
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    department VARCHAR(40) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (tenant_id, user_id, department)
);

CREATE INDEX idx_staff_department_tenant_dept
    ON staff_department (tenant_id, department);
