-- ============================================================================
-- Flyway V021: Sprint 3 status correction and tenant/location integrity.
-- Existing rows are preserved; migration fails transactionally if any
-- historical relationship violates the new constraints.
-- ============================================================================

-- V010's workflow check was replaced by V011. Normalize the legacy value before
-- tightening the check, including the append-only status history.
ALTER TABLE customer_order DROP CONSTRAINT IF EXISTS customer_order_status_check;
UPDATE customer_order SET status = 'PREPARING' WHERE status = 'IN_PREPARATION';
UPDATE order_status_history SET from_status = 'PREPARING' WHERE from_status = 'IN_PREPARATION';
UPDATE order_status_history SET to_status = 'PREPARING' WHERE to_status = 'IN_PREPARATION';

ALTER TABLE customer_order
    ADD CONSTRAINT customer_order_status_check CHECK (
        status IN ('PLACED', 'ACCEPTED', 'PREPARING', 'READY', 'SERVED',
                   'COMPLETED', 'REJECTED', 'CANCELLED')
    );

-- Composite candidate keys used by the tenant-scoped foreign keys below.
ALTER TABLE organisation ADD CONSTRAINT uq_organisation_tenant_id UNIQUE (tenant_id, id);
ALTER TABLE location ADD CONSTRAINT uq_location_tenant_id UNIQUE (tenant_id, id);
ALTER TABLE department ADD CONSTRAINT uq_department_tenant_location_id UNIQUE (tenant_id, location_id, id);
ALTER TABLE app_user ADD CONSTRAINT uq_app_user_tenant_id UNIQUE (tenant_id, id);
ALTER TABLE space ADD CONSTRAINT uq_space_tenant_location_id UNIQUE (tenant_id, location_id, id);
ALTER TABLE resource ADD CONSTRAINT uq_resource_tenant_location_id UNIQUE (tenant_id, location_id, id);
ALTER TABLE customer_session ADD CONSTRAINT uq_session_tenant_venue_id UNIQUE (tenant_id, venue_id, id);
ALTER TABLE menu_item ADD CONSTRAINT uq_menu_item_tenant_id UNIQUE (tenant_id, id);
ALTER TABLE customer_order ADD CONSTRAINT uq_order_tenant_id UNIQUE (tenant_id, id);
ALTER TABLE customer_order ADD CONSTRAINT uq_order_tenant_venue_id UNIQUE (tenant_id, venue_id, id);
ALTER TABLE order_item ADD CONSTRAINT uq_order_item_tenant_id UNIQUE (tenant_id, id);
ALTER TABLE department_ticket ADD CONSTRAINT uq_ticket_tenant_id UNIQUE (tenant_id, id);
ALTER TABLE department_ticket ADD CONSTRAINT uq_ticket_tenant_venue_id UNIQUE (tenant_id, venue_id, id);
ALTER TABLE payment ADD CONSTRAINT uq_payment_tenant_id UNIQUE (tenant_id, id);
ALTER TABLE payment ADD CONSTRAINT uq_payment_tenant_venue_id UNIQUE (tenant_id, venue_id, id);
ALTER TABLE refund ADD CONSTRAINT uq_refund_tenant_id UNIQUE (tenant_id, id);
ALTER TABLE refund ADD CONSTRAINT uq_refund_tenant_venue_id UNIQUE (tenant_id, venue_id, id);
ALTER TABLE notification ADD CONSTRAINT uq_notification_tenant_id UNIQUE (tenant_id, id);

-- Ensure tenant and location ownership for venue-scoped rows.
ALTER TABLE location ADD CONSTRAINT fk_location_tenant_organisation
    FOREIGN KEY (tenant_id, organisation_id) REFERENCES organisation (tenant_id, id) ON DELETE CASCADE;
ALTER TABLE department ADD CONSTRAINT fk_department_tenant_location
    FOREIGN KEY (tenant_id, location_id) REFERENCES location (tenant_id, id) ON DELETE CASCADE;
ALTER TABLE resource ADD CONSTRAINT fk_resource_tenant_location
    FOREIGN KEY (tenant_id, location_id) REFERENCES location (tenant_id, id) ON DELETE CASCADE;
ALTER TABLE customer_session ADD CONSTRAINT fk_session_tenant_venue
    FOREIGN KEY (tenant_id, venue_id) REFERENCES location (tenant_id, id) ON DELETE CASCADE;
ALTER TABLE customer_session ADD CONSTRAINT fk_session_tenant_venue_resource
    FOREIGN KEY (tenant_id, venue_id, resource_id)
    REFERENCES resource (tenant_id, location_id, id) ON DELETE CASCADE;
ALTER TABLE menu_item ADD CONSTRAINT fk_menu_item_tenant_venue
    FOREIGN KEY (tenant_id, venue_id) REFERENCES location (tenant_id, id) ON DELETE CASCADE;
ALTER TABLE customer_order ADD CONSTRAINT fk_order_tenant_venue
    FOREIGN KEY (tenant_id, venue_id) REFERENCES location (tenant_id, id) ON DELETE CASCADE;
ALTER TABLE customer_order ADD CONSTRAINT fk_order_tenant_venue_session
    FOREIGN KEY (tenant_id, venue_id, session_id)
    REFERENCES customer_session (tenant_id, venue_id, id) ON DELETE CASCADE;

-- Tenant-consistent Sprint 3 relationships.
ALTER TABLE order_status_history ADD CONSTRAINT fk_order_history_tenant_order
    FOREIGN KEY (tenant_id, order_id) REFERENCES customer_order (tenant_id, id) ON DELETE CASCADE;
ALTER TABLE order_item ADD CONSTRAINT fk_order_item_tenant_order
    FOREIGN KEY (tenant_id, order_id) REFERENCES customer_order (tenant_id, id) ON DELETE CASCADE;
ALTER TABLE order_item ADD CONSTRAINT fk_order_item_tenant_menu_item
    FOREIGN KEY (tenant_id, menu_item_id) REFERENCES menu_item (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE department_ticket ADD CONSTRAINT fk_ticket_tenant_venue
    FOREIGN KEY (tenant_id, venue_id) REFERENCES location (tenant_id, id) ON DELETE CASCADE;
ALTER TABLE department_ticket ADD CONSTRAINT fk_ticket_tenant_venue_order
    FOREIGN KEY (tenant_id, venue_id, order_id)
    REFERENCES customer_order (tenant_id, venue_id, id) ON DELETE CASCADE;
ALTER TABLE ticket_item ADD CONSTRAINT fk_ticket_item_tenant_ticket
    FOREIGN KEY (tenant_id, ticket_id) REFERENCES department_ticket (tenant_id, id) ON DELETE CASCADE;
ALTER TABLE ticket_item ADD CONSTRAINT fk_ticket_item_tenant_order_item
    FOREIGN KEY (tenant_id, order_item_id) REFERENCES order_item (tenant_id, id) ON DELETE CASCADE;
ALTER TABLE staff_department ADD CONSTRAINT fk_staff_department_tenant_user
    FOREIGN KEY (tenant_id, user_id) REFERENCES app_user (tenant_id, id) ON DELETE CASCADE;
ALTER TABLE payment ADD CONSTRAINT fk_payment_tenant_venue
    FOREIGN KEY (tenant_id, venue_id) REFERENCES location (tenant_id, id) ON DELETE CASCADE;
ALTER TABLE payment ADD CONSTRAINT fk_payment_tenant_venue_session
    FOREIGN KEY (tenant_id, venue_id, session_id)
    REFERENCES customer_session (tenant_id, venue_id, id) ON DELETE CASCADE;
ALTER TABLE payment_order_link ADD CONSTRAINT fk_payment_link_tenant_payment
    FOREIGN KEY (tenant_id, payment_id) REFERENCES payment (tenant_id, id) ON DELETE CASCADE;
ALTER TABLE payment_order_link ADD CONSTRAINT fk_payment_link_tenant_order
    FOREIGN KEY (tenant_id, order_id) REFERENCES customer_order (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE refund ADD CONSTRAINT fk_refund_tenant_venue
    FOREIGN KEY (tenant_id, venue_id) REFERENCES location (tenant_id, id) ON DELETE CASCADE;
ALTER TABLE refund ADD CONSTRAINT fk_refund_tenant_venue_payment
    FOREIGN KEY (tenant_id, venue_id, payment_id)
    REFERENCES payment (tenant_id, venue_id, id) ON DELETE RESTRICT;
ALTER TABLE refund ADD CONSTRAINT fk_refund_tenant_requester
    FOREIGN KEY (tenant_id, requested_by) REFERENCES app_user (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE receipt_counter ADD CONSTRAINT fk_receipt_counter_tenant_venue
    FOREIGN KEY (tenant_id, venue_id) REFERENCES location (tenant_id, id) ON DELETE CASCADE;
ALTER TABLE receipt ADD CONSTRAINT fk_receipt_tenant_venue
    FOREIGN KEY (tenant_id, venue_id) REFERENCES location (tenant_id, id) ON DELETE CASCADE;
ALTER TABLE receipt ADD CONSTRAINT fk_receipt_tenant_venue_session
    FOREIGN KEY (tenant_id, venue_id, session_id)
    REFERENCES customer_session (tenant_id, venue_id, id) ON DELETE CASCADE;
ALTER TABLE receipt ADD CONSTRAINT fk_receipt_tenant_payment
    FOREIGN KEY (tenant_id, payment_id) REFERENCES payment (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE receipt ADD CONSTRAINT fk_receipt_tenant_refund
    FOREIGN KEY (tenant_id, refund_id) REFERENCES refund (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE notification ADD CONSTRAINT fk_notification_tenant_venue
    FOREIGN KEY (tenant_id, venue_id) REFERENCES location (tenant_id, id) ON DELETE CASCADE;
ALTER TABLE notification_read ADD CONSTRAINT fk_notification_read_tenant_notification
    FOREIGN KEY (tenant_id, notification_id) REFERENCES notification (tenant_id, id) ON DELETE CASCADE;
ALTER TABLE notification_read ADD CONSTRAINT fk_notification_read_tenant_user
    FOREIGN KEY (tenant_id, user_id) REFERENCES app_user (tenant_id, id) ON DELETE CASCADE;
ALTER TABLE location_setting ADD CONSTRAINT fk_location_setting_tenant_location
    FOREIGN KEY (tenant_id, location_id) REFERENCES location (tenant_id, id) ON DELETE CASCADE;
ALTER TABLE feature_flag ADD CONSTRAINT fk_feature_flag_tenant_location
    FOREIGN KEY (tenant_id, location_id) REFERENCES location (tenant_id, id) ON DELETE CASCADE;
ALTER TABLE ai_suggestion ADD CONSTRAINT fk_ai_suggestion_tenant_venue
    FOREIGN KEY (tenant_id, venue_id) REFERENCES location (tenant_id, id) ON DELETE CASCADE;
ALTER TABLE stock_level ADD CONSTRAINT fk_stock_level_tenant_menu_item
    FOREIGN KEY (tenant_id, menu_item_id) REFERENCES menu_item (tenant_id, id) ON DELETE CASCADE;

-- These relationships cannot use a composite FK without changing the existing
-- nullable columns or adding redundant venue/order columns. Refuse migration if
-- current rows violate them, then guard all future writes with scoped triggers.
DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM app_user u
        WHERE u.tenant_id IS NOT NULL AND (
            (u.organisation_id IS NOT NULL AND NOT EXISTS (
                SELECT 1 FROM organisation o WHERE o.tenant_id = u.tenant_id AND o.id = u.organisation_id
            )) OR
            (u.location_id IS NOT NULL AND NOT EXISTS (
                SELECT 1 FROM location l
                WHERE l.tenant_id = u.tenant_id AND l.id = u.location_id
                  AND (u.organisation_id IS NULL OR l.organisation_id = u.organisation_id)
            )) OR
            (u.department_id IS NOT NULL AND (
                u.location_id IS NULL OR NOT EXISTS (
                SELECT 1 FROM department d
                WHERE d.tenant_id = u.tenant_id AND d.location_id = u.location_id AND d.id = u.department_id
                )
            ))
        )
    ) THEN
        RAISE EXCEPTION 'V019 preflight failed: app_user tenant/hierarchy mismatch; inspect app_user organisation_id, location_id, and department_id before retrying';
    END IF;

    IF EXISTS (
        SELECT 1 FROM resource r
        WHERE (r.space_id IS NOT NULL AND NOT EXISTS (
            SELECT 1 FROM space s
            WHERE s.tenant_id = r.tenant_id AND s.location_id = r.location_id AND s.id = r.space_id
        )) OR
        (r.department_id IS NOT NULL AND NOT EXISTS (
            SELECT 1 FROM department d
            WHERE d.tenant_id = r.tenant_id AND d.location_id = r.location_id AND d.id = r.department_id
        ))
    ) THEN
        RAISE EXCEPTION 'V019 preflight failed: resource space/department belongs to another tenant or location; inspect resource rows before retrying';
    END IF;

    IF EXISTS (
        SELECT 1 FROM menu_item m
        WHERE m.department_id IS NOT NULL AND NOT EXISTS (
            SELECT 1 FROM department d
            WHERE d.tenant_id = m.tenant_id AND d.location_id = m.venue_id AND d.id = m.department_id
        )
    ) THEN
        RAISE EXCEPTION 'V019 preflight failed: menu_item department belongs to another tenant or location; inspect menu_item rows before retrying';
    END IF;

    IF EXISTS (
        SELECT 1 FROM payment p
        JOIN app_user u ON u.id = p.settled_by
        WHERE p.settled_by IS NOT NULL AND (u.tenant_id IS NULL OR u.tenant_id <> p.tenant_id)
    ) OR EXISTS (
        SELECT 1 FROM refund f
        JOIN app_user u ON u.id = f.decided_by
        WHERE f.decided_by IS NOT NULL AND (u.tenant_id IS NULL OR u.tenant_id <> f.tenant_id)
    ) THEN
        RAISE EXCEPTION 'V019 preflight failed: payment/refund staff actor belongs to another tenant; inspect settled_by and decided_by before retrying';
    END IF;

    IF EXISTS (
        SELECT 1 FROM feature_flag f
        JOIN app_user u ON u.id = f.changed_by
        WHERE f.changed_by IS NOT NULL
          AND u.tenant_id IS DISTINCT FROM f.tenant_id
          AND NOT (u.tenant_id IS NULL AND u.role = 'PLATFORM_ADMIN')
    ) THEN
        RAISE EXCEPTION 'V019 preflight failed: feature_flag changed_by is not a same-tenant user or platform admin; inspect feature_flag rows before retrying';
    END IF;

    IF EXISTS (
        SELECT 1 FROM order_status_history h
        JOIN app_user u ON u.id = h.actor_id
        WHERE h.actor_type = 'STAFF' AND h.actor_id IS NOT NULL
          AND (u.tenant_id IS NULL OR u.tenant_id <> h.tenant_id)
    ) THEN
        RAISE EXCEPTION 'V019 preflight failed: staff order-history actor belongs to another tenant; inspect order_status_history rows before retrying';
    END IF;

    IF EXISTS (
        SELECT 1 FROM order_item oi
        JOIN customer_order o ON o.id = oi.order_id AND o.tenant_id = oi.tenant_id
        JOIN menu_item m ON m.id = oi.menu_item_id AND m.tenant_id = oi.tenant_id
        WHERE o.venue_id <> m.venue_id
    ) THEN
        RAISE EXCEPTION 'V019 preflight failed: order_item references a menu item from another location; inspect order_item rows before retrying';
    END IF;

    IF EXISTS (
        SELECT 1 FROM ticket_item ti
        JOIN department_ticket t ON t.id = ti.ticket_id AND t.tenant_id = ti.tenant_id
        JOIN order_item oi ON oi.id = ti.order_item_id AND oi.tenant_id = ti.tenant_id
        WHERE t.order_id <> oi.order_id
    ) THEN
        RAISE EXCEPTION 'V019 preflight failed: ticket_item is linked to an item from another order; inspect ticket_item rows before retrying';
    END IF;

    IF EXISTS (
        SELECT 1 FROM payment_order_link pol
        JOIN payment p ON p.id = pol.payment_id AND p.tenant_id = pol.tenant_id
        JOIN customer_order o ON o.id = pol.order_id AND o.tenant_id = pol.tenant_id
        WHERE p.venue_id <> o.venue_id OR p.session_id <> o.session_id
    ) THEN
        RAISE EXCEPTION 'V019 preflight failed: payment_order_link crosses venue/session boundaries; inspect payment_order_link rows before retrying';
    END IF;

    IF EXISTS (
        SELECT 1 FROM receipt r
        JOIN payment p ON p.id = r.payment_id AND p.tenant_id = r.tenant_id
        WHERE r.payment_id IS NOT NULL AND (r.venue_id <> p.venue_id OR r.session_id <> p.session_id)
    ) OR EXISTS (
        SELECT 1 FROM receipt r
        JOIN refund f ON f.id = r.refund_id AND f.tenant_id = r.tenant_id
        JOIN payment p ON p.id = f.payment_id AND p.tenant_id = f.tenant_id
        WHERE r.refund_id IS NOT NULL AND (r.venue_id <> p.venue_id OR r.session_id <> p.session_id)
    ) THEN
        RAISE EXCEPTION 'V019 preflight failed: receipt payment/refund does not match its venue/session; inspect receipt rows before retrying';
    END IF;
END $$;

CREATE FUNCTION enforce_optional_tenant_hierarchy() RETURNS trigger AS $$
BEGIN
    IF TG_TABLE_NAME = 'app_user' THEN
        IF NEW.tenant_id IS NOT NULL THEN
            IF NEW.organisation_id IS NOT NULL AND NOT EXISTS (
                SELECT 1 FROM organisation o WHERE o.tenant_id = NEW.tenant_id AND o.id = NEW.organisation_id
            ) THEN
                RAISE EXCEPTION 'app_user organisation must belong to its tenant' USING ERRCODE = '23503';
            END IF;
            IF NEW.location_id IS NOT NULL AND NOT EXISTS (
                SELECT 1 FROM location l
                WHERE l.tenant_id = NEW.tenant_id AND l.id = NEW.location_id
                  AND (NEW.organisation_id IS NULL OR l.organisation_id = NEW.organisation_id)
            ) THEN
                RAISE EXCEPTION 'app_user location must belong to its tenant and organisation' USING ERRCODE = '23503';
            END IF;
            IF NEW.department_id IS NOT NULL AND (
                NEW.location_id IS NULL OR NOT EXISTS (
                    SELECT 1 FROM department d
                    WHERE d.tenant_id = NEW.tenant_id AND d.location_id = NEW.location_id AND d.id = NEW.department_id
                )
            ) THEN
                RAISE EXCEPTION 'app_user department must belong to its tenant and location' USING ERRCODE = '23503';
            END IF;
        END IF;
        IF TG_OP = 'UPDATE' AND (NEW.tenant_id IS DISTINCT FROM OLD.tenant_id OR NEW.role IS DISTINCT FROM OLD.role) THEN
            IF EXISTS (
                SELECT 1 FROM payment p
                WHERE p.settled_by = NEW.id AND p.tenant_id IS DISTINCT FROM NEW.tenant_id
            ) OR EXISTS (
                SELECT 1 FROM refund f
                WHERE f.decided_by = NEW.id AND f.tenant_id IS DISTINCT FROM NEW.tenant_id
            ) OR EXISTS (
                SELECT 1 FROM order_status_history h
                WHERE h.actor_type = 'STAFF' AND h.actor_id = NEW.id
                  AND h.tenant_id IS DISTINCT FROM NEW.tenant_id
            ) OR EXISTS (
                SELECT 1 FROM feature_flag f
                WHERE f.changed_by = NEW.id
                  AND NOT (f.tenant_id = NEW.tenant_id OR (NEW.tenant_id IS NULL AND NEW.role = 'PLATFORM_ADMIN'))
            ) THEN
                RAISE EXCEPTION 'staff tenant cannot change while its audit or business records reference the current scope' USING ERRCODE = '23503';
            END IF;
        END IF;
    ELSIF TG_TABLE_NAME = 'resource' THEN
        IF NEW.space_id IS NOT NULL AND NOT EXISTS (
            SELECT 1 FROM space s
            WHERE s.tenant_id = NEW.tenant_id AND s.location_id = NEW.location_id AND s.id = NEW.space_id
        ) THEN
            RAISE EXCEPTION 'resource space must belong to its tenant and location' USING ERRCODE = '23503';
        END IF;
        IF NEW.department_id IS NOT NULL AND NOT EXISTS (
            SELECT 1 FROM department d
            WHERE d.tenant_id = NEW.tenant_id AND d.location_id = NEW.location_id AND d.id = NEW.department_id
        ) THEN
            RAISE EXCEPTION 'resource department must belong to its tenant and location' USING ERRCODE = '23503';
        END IF;
    ELSIF TG_TABLE_NAME = 'payment' THEN
        IF NEW.settled_by IS NOT NULL AND NOT EXISTS (
            SELECT 1 FROM app_user u WHERE u.tenant_id = NEW.tenant_id AND u.id = NEW.settled_by
        ) THEN
            RAISE EXCEPTION 'payment settlement actor must belong to its tenant' USING ERRCODE = '23503';
        END IF;
    ELSIF TG_TABLE_NAME = 'refund' THEN
        IF NEW.decided_by IS NOT NULL AND NOT EXISTS (
            SELECT 1 FROM app_user u WHERE u.tenant_id = NEW.tenant_id AND u.id = NEW.decided_by
        ) THEN
            RAISE EXCEPTION 'refund decision actor must belong to its tenant' USING ERRCODE = '23503';
        END IF;
    ELSIF TG_TABLE_NAME = 'menu_item' THEN
        IF NEW.department_id IS NOT NULL AND NOT EXISTS (
            SELECT 1 FROM department d
            WHERE d.tenant_id = NEW.tenant_id AND d.location_id = NEW.venue_id AND d.id = NEW.department_id
        ) THEN
            RAISE EXCEPTION 'menu_item department must belong to its tenant and location' USING ERRCODE = '23503';
        END IF;
    ELSIF TG_TABLE_NAME = 'feature_flag' THEN
        IF NEW.changed_by IS NOT NULL AND NOT EXISTS (
            SELECT 1 FROM app_user u
            WHERE u.id = NEW.changed_by
              AND (u.tenant_id = NEW.tenant_id OR (u.tenant_id IS NULL AND u.role = 'PLATFORM_ADMIN'))
        ) THEN
            RAISE EXCEPTION 'feature_flag actor must belong to its tenant or be a platform admin' USING ERRCODE = '23503';
        END IF;
    ELSIF TG_TABLE_NAME = 'department' THEN
        IF EXISTS (
            SELECT 1 FROM app_user u
            WHERE u.department_id = NEW.id
              AND (u.tenant_id <> NEW.tenant_id OR u.location_id <> NEW.location_id)
        ) OR EXISTS (
            SELECT 1 FROM resource r
            WHERE r.department_id = NEW.id
              AND (r.tenant_id <> NEW.tenant_id OR r.location_id <> NEW.location_id)
        ) OR EXISTS (
            SELECT 1 FROM menu_item m
            WHERE m.department_id = NEW.id
              AND (m.tenant_id <> NEW.tenant_id OR m.venue_id <> NEW.location_id)
        ) THEN
            RAISE EXCEPTION 'department tenant/location cannot change while linked users or resources use its current scope' USING ERRCODE = '23503';
        END IF;
    ELSIF TG_TABLE_NAME = 'space' THEN
        IF EXISTS (
            SELECT 1 FROM resource r
            WHERE r.space_id = NEW.id
              AND (r.tenant_id <> NEW.tenant_id OR r.location_id <> NEW.location_id)
        ) THEN
            RAISE EXCEPTION 'space tenant/location cannot change while linked resources use its current scope' USING ERRCODE = '23503';
        END IF;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_app_user_tenant_hierarchy
    BEFORE INSERT OR UPDATE ON app_user
    FOR EACH ROW EXECUTE FUNCTION enforce_optional_tenant_hierarchy();
CREATE TRIGGER trg_resource_tenant_hierarchy
    BEFORE INSERT OR UPDATE ON resource
    FOR EACH ROW EXECUTE FUNCTION enforce_optional_tenant_hierarchy();
CREATE TRIGGER trg_menu_item_tenant_hierarchy
    BEFORE INSERT OR UPDATE ON menu_item
    FOR EACH ROW EXECUTE FUNCTION enforce_optional_tenant_hierarchy();
CREATE TRIGGER trg_payment_tenant_actor
    BEFORE INSERT OR UPDATE ON payment
    FOR EACH ROW EXECUTE FUNCTION enforce_optional_tenant_hierarchy();
CREATE TRIGGER trg_refund_tenant_actor
    BEFORE INSERT OR UPDATE ON refund
    FOR EACH ROW EXECUTE FUNCTION enforce_optional_tenant_hierarchy();
CREATE TRIGGER trg_feature_flag_tenant_actor
    BEFORE INSERT OR UPDATE ON feature_flag
    FOR EACH ROW EXECUTE FUNCTION enforce_optional_tenant_hierarchy();
CREATE TRIGGER trg_department_hierarchy_scope
    BEFORE UPDATE OF tenant_id, location_id ON department
    FOR EACH ROW EXECUTE FUNCTION enforce_optional_tenant_hierarchy();
CREATE TRIGGER trg_space_hierarchy_scope
    BEFORE UPDATE OF tenant_id, location_id ON space
    FOR EACH ROW EXECUTE FUNCTION enforce_optional_tenant_hierarchy();

CREATE FUNCTION enforce_sprint3_relationship_scope() RETURNS trigger AS $$
DECLARE
    parent_venue UUID;
    referenced_venue UUID;
    parent_session UUID;
    referenced_session UUID;
    parent_order UUID;
    referenced_order UUID;
BEGIN
    IF TG_TABLE_NAME = 'order_item' THEN
        SELECT o.venue_id, m.venue_id INTO parent_venue, referenced_venue
        FROM customer_order o JOIN menu_item m ON m.id = NEW.menu_item_id
        WHERE o.id = NEW.order_id AND o.tenant_id = NEW.tenant_id AND m.tenant_id = NEW.tenant_id;
        IF FOUND AND parent_venue <> referenced_venue THEN
            RAISE EXCEPTION 'order_item menu item must belong to the order location' USING ERRCODE = '23503';
        END IF;
        IF EXISTS (
            SELECT 1 FROM ticket_item ti
            JOIN department_ticket t ON t.id = ti.ticket_id AND t.tenant_id = ti.tenant_id
            WHERE ti.order_item_id = NEW.id AND ti.tenant_id = NEW.tenant_id
              AND t.order_id <> NEW.order_id
        ) THEN
            RAISE EXCEPTION 'order_item must remain in the order referenced by its department ticket' USING ERRCODE = '23503';
        END IF;
    ELSIF TG_TABLE_NAME = 'ticket_item' THEN
        SELECT t.order_id, oi.order_id INTO parent_order, referenced_order
        FROM department_ticket t JOIN order_item oi ON oi.id = NEW.order_item_id
        WHERE t.id = NEW.ticket_id AND t.tenant_id = NEW.tenant_id AND oi.tenant_id = NEW.tenant_id;
        IF FOUND AND parent_order <> referenced_order THEN
            RAISE EXCEPTION 'ticket_item order item must belong to its ticket order' USING ERRCODE = '23503';
        END IF;
    ELSIF TG_TABLE_NAME = 'payment_order_link' THEN
        SELECT p.venue_id, o.venue_id, p.session_id, o.session_id
        INTO parent_venue, referenced_venue, parent_session, referenced_session
        FROM payment p JOIN customer_order o ON o.id = NEW.order_id
        WHERE p.id = NEW.payment_id AND p.tenant_id = NEW.tenant_id AND o.tenant_id = NEW.tenant_id;
        IF FOUND AND (parent_venue <> referenced_venue OR parent_session <> referenced_session) THEN
            RAISE EXCEPTION 'payment_order_link order must belong to the payment venue and session' USING ERRCODE = '23503';
        END IF;
    ELSIF TG_TABLE_NAME = 'receipt' THEN
        IF NEW.payment_id IS NOT NULL THEN
            SELECT p.venue_id, p.session_id INTO parent_venue, parent_session
            FROM payment p WHERE p.id = NEW.payment_id AND p.tenant_id = NEW.tenant_id;
            IF FOUND AND (parent_venue <> NEW.venue_id OR parent_session <> NEW.session_id) THEN
                RAISE EXCEPTION 'payment receipt must match its payment venue and session' USING ERRCODE = '23503';
            END IF;
        END IF;
        IF NEW.refund_id IS NOT NULL THEN
            SELECT p.venue_id, p.session_id INTO parent_venue, parent_session
            FROM refund f JOIN payment p ON p.id = f.payment_id
            WHERE f.id = NEW.refund_id AND f.tenant_id = NEW.tenant_id;
            IF FOUND AND (parent_venue <> NEW.venue_id OR parent_session <> NEW.session_id) THEN
                RAISE EXCEPTION 'refund receipt must match its payment venue and session' USING ERRCODE = '23503';
            END IF;
        END IF;
    ELSIF TG_TABLE_NAME = 'order_status_history' THEN
        IF NEW.actor_type = 'STAFF' AND NEW.actor_id IS NOT NULL AND NOT EXISTS (
            SELECT 1 FROM app_user u WHERE u.tenant_id = NEW.tenant_id AND u.id = NEW.actor_id
        ) THEN
            RAISE EXCEPTION 'staff order-history actor must belong to its tenant' USING ERRCODE = '23503';
        END IF;
    ELSIF TG_TABLE_NAME = 'customer_order' THEN
        IF EXISTS (
            SELECT 1 FROM order_item oi
            JOIN menu_item m ON m.id = oi.menu_item_id AND m.tenant_id = oi.tenant_id
            WHERE oi.order_id = NEW.id AND oi.tenant_id = NEW.tenant_id
              AND m.venue_id <> NEW.venue_id
        ) OR EXISTS (
            SELECT 1 FROM payment_order_link pol
            JOIN payment p ON p.id = pol.payment_id AND p.tenant_id = pol.tenant_id
            WHERE pol.order_id = NEW.id AND pol.tenant_id = NEW.tenant_id
              AND (p.venue_id <> NEW.venue_id OR p.session_id <> NEW.session_id)
        ) THEN
            RAISE EXCEPTION 'customer_order venue/session cannot change across linked items or payments' USING ERRCODE = '23503';
        END IF;
    ELSIF TG_TABLE_NAME = 'menu_item' THEN
        IF EXISTS (
            SELECT 1 FROM order_item oi
            JOIN customer_order o ON o.id = oi.order_id AND o.tenant_id = oi.tenant_id
            WHERE oi.menu_item_id = NEW.id AND oi.tenant_id = NEW.tenant_id
              AND o.venue_id <> NEW.venue_id
        ) THEN
            RAISE EXCEPTION 'menu_item location cannot change while linked order items use another location' USING ERRCODE = '23503';
        END IF;
    ELSIF TG_TABLE_NAME = 'department_ticket' THEN
        IF EXISTS (
            SELECT 1 FROM ticket_item ti
            JOIN order_item oi ON oi.id = ti.order_item_id AND oi.tenant_id = ti.tenant_id
            WHERE ti.ticket_id = NEW.id AND ti.tenant_id = NEW.tenant_id
              AND oi.order_id <> NEW.order_id
        ) THEN
            RAISE EXCEPTION 'department_ticket order cannot change while its items belong to another order' USING ERRCODE = '23503';
        END IF;
    ELSIF TG_TABLE_NAME = 'payment' THEN
        IF EXISTS (
            SELECT 1 FROM payment_order_link pol
            JOIN customer_order o ON o.id = pol.order_id AND o.tenant_id = pol.tenant_id
            WHERE pol.payment_id = NEW.id AND pol.tenant_id = NEW.tenant_id
              AND (o.venue_id <> NEW.venue_id OR o.session_id <> NEW.session_id)
        ) OR EXISTS (
            SELECT 1 FROM receipt r
            WHERE r.payment_id = NEW.id AND r.tenant_id = NEW.tenant_id
              AND (r.venue_id <> NEW.venue_id OR r.session_id <> NEW.session_id)
        ) THEN
            RAISE EXCEPTION 'payment venue/session cannot change while linked orders or receipts exist' USING ERRCODE = '23503';
        END IF;
    ELSIF TG_TABLE_NAME = 'refund' THEN
        IF EXISTS (
            SELECT 1 FROM receipt r
            JOIN payment p ON p.id = NEW.payment_id AND p.tenant_id = NEW.tenant_id
            WHERE r.refund_id = NEW.id AND r.tenant_id = NEW.tenant_id
              AND (r.venue_id <> p.venue_id OR r.session_id <> p.session_id)
        ) THEN
            RAISE EXCEPTION 'refund payment cannot change while its receipt references another session' USING ERRCODE = '23503';
        END IF;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_order_item_relationship_scope
    BEFORE INSERT OR UPDATE ON order_item
    FOR EACH ROW EXECUTE FUNCTION enforce_sprint3_relationship_scope();
CREATE TRIGGER trg_order_parent_scope
    BEFORE UPDATE OF venue_id, session_id ON customer_order
    FOR EACH ROW EXECUTE FUNCTION enforce_sprint3_relationship_scope();
CREATE TRIGGER trg_menu_item_parent_scope
    BEFORE UPDATE OF venue_id ON menu_item
    FOR EACH ROW EXECUTE FUNCTION enforce_sprint3_relationship_scope();
CREATE TRIGGER trg_ticket_item_relationship_scope
    BEFORE INSERT OR UPDATE ON ticket_item
    FOR EACH ROW EXECUTE FUNCTION enforce_sprint3_relationship_scope();
CREATE TRIGGER trg_order_item_parent_scope
    BEFORE UPDATE OF order_id ON order_item
    FOR EACH ROW EXECUTE FUNCTION enforce_sprint3_relationship_scope();
CREATE TRIGGER trg_ticket_parent_scope
    BEFORE UPDATE OF order_id ON department_ticket
    FOR EACH ROW EXECUTE FUNCTION enforce_sprint3_relationship_scope();
CREATE TRIGGER trg_payment_order_link_relationship_scope
    BEFORE INSERT OR UPDATE ON payment_order_link
    FOR EACH ROW EXECUTE FUNCTION enforce_sprint3_relationship_scope();
CREATE TRIGGER trg_payment_parent_scope
    BEFORE UPDATE OF venue_id, session_id ON payment
    FOR EACH ROW EXECUTE FUNCTION enforce_sprint3_relationship_scope();
CREATE TRIGGER trg_receipt_relationship_scope
    BEFORE INSERT OR UPDATE ON receipt
    FOR EACH ROW EXECUTE FUNCTION enforce_sprint3_relationship_scope();
CREATE TRIGGER trg_refund_parent_scope
    BEFORE UPDATE OF payment_id, venue_id ON refund
    FOR EACH ROW EXECUTE FUNCTION enforce_sprint3_relationship_scope();
CREATE TRIGGER trg_order_history_actor_scope
    BEFORE INSERT OR UPDATE ON order_status_history
    FOR EACH ROW EXECUTE FUNCTION enforce_sprint3_relationship_scope();
