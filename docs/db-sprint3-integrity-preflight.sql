-- Read-only preflight for Flyway V018 and V019.
-- Run against the target database before deploying these migrations. Any returned row is a
-- relationship mismatch to investigate; this script never changes data.
-- Legacy IN_PREPARATION rows are reported separately because V018 normalizes
-- them to PREPARING.

SELECT relationship, record_id
FROM (
    SELECT 'location -> tenant organisation' AS relationship, l.id::text AS record_id
    FROM location l
    LEFT JOIN organisation o ON o.id = l.organisation_id AND o.tenant_id = l.tenant_id
    WHERE o.id IS NULL

    UNION ALL
    SELECT 'department -> tenant location', d.id::text
    FROM department d
    LEFT JOIN location l ON l.id = d.location_id AND l.tenant_id = d.tenant_id
    WHERE l.id IS NULL

    UNION ALL
    SELECT 'space -> same-location parent', child.id::text
    FROM space child
    LEFT JOIN space parent
      ON parent.id = child.parent_space_id
     AND parent.tenant_id = child.tenant_id
     AND parent.location_id = child.location_id
    WHERE child.parent_space_id IS NOT NULL AND parent.id IS NULL

    UNION ALL
    SELECT 'resource -> tenant location', r.id::text
    FROM resource r
    LEFT JOIN location l ON l.id = r.location_id AND l.tenant_id = r.tenant_id
    WHERE l.id IS NULL

    UNION ALL
    SELECT 'resource -> same-location space', r.id::text
    FROM resource r
    LEFT JOIN space s
      ON s.id = r.space_id AND s.tenant_id = r.tenant_id AND s.location_id = r.location_id
    WHERE r.space_id IS NOT NULL AND s.id IS NULL

    UNION ALL
    SELECT 'resource -> same-location department', r.id::text
    FROM resource r
    LEFT JOIN department d
      ON d.id = r.department_id AND d.tenant_id = r.tenant_id AND d.location_id = r.location_id
    WHERE r.department_id IS NOT NULL AND d.id IS NULL

    UNION ALL
    SELECT 'customer_session -> tenant venue', s.id::text
    FROM customer_session s
    LEFT JOIN location l ON l.id = s.venue_id AND l.tenant_id = s.tenant_id
    WHERE l.id IS NULL

    UNION ALL
    SELECT 'customer_session -> same-venue resource', s.id::text
    FROM customer_session s
    LEFT JOIN resource r
      ON r.id = s.resource_id AND r.tenant_id = s.tenant_id AND r.location_id = s.venue_id
    WHERE r.id IS NULL

    UNION ALL
    SELECT 'menu_item -> tenant venue', m.id::text
    FROM menu_item m
    LEFT JOIN location l ON l.id = m.venue_id AND l.tenant_id = m.tenant_id
    WHERE l.id IS NULL

    UNION ALL
    SELECT 'menu_item -> same-location department', m.id::text
    FROM menu_item m
    LEFT JOIN department d
      ON d.id = m.department_id AND d.tenant_id = m.tenant_id AND d.location_id = m.venue_id
    WHERE m.department_id IS NOT NULL AND d.id IS NULL

    UNION ALL
    SELECT 'customer_order -> tenant venue', o.id::text
    FROM customer_order o
    LEFT JOIN location l ON l.id = o.venue_id AND l.tenant_id = o.tenant_id
    WHERE l.id IS NULL

    UNION ALL
    SELECT 'customer_order -> same-venue session', o.id::text
    FROM customer_order o
    LEFT JOIN customer_session s
      ON s.id = o.session_id AND s.tenant_id = o.tenant_id AND s.venue_id = o.venue_id
    WHERE s.id IS NULL

    UNION ALL
    SELECT 'order_status_history -> tenant order', h.id::text
    FROM order_status_history h
    LEFT JOIN customer_order o ON o.id = h.order_id AND o.tenant_id = h.tenant_id
    WHERE o.id IS NULL

    UNION ALL
    SELECT 'order_item -> tenant order', oi.id::text
    FROM order_item oi
    LEFT JOIN customer_order o ON o.id = oi.order_id AND o.tenant_id = oi.tenant_id
    WHERE o.id IS NULL

    UNION ALL
    SELECT 'order_item -> tenant menu item', oi.id::text
    FROM order_item oi
    LEFT JOIN menu_item m ON m.id = oi.menu_item_id AND m.tenant_id = oi.tenant_id
    WHERE m.id IS NULL

    UNION ALL
    SELECT 'order_item -> same-venue menu item', oi.id::text
    FROM order_item oi
    JOIN customer_order o ON o.id = oi.order_id AND o.tenant_id = oi.tenant_id
    JOIN menu_item m ON m.id = oi.menu_item_id AND m.tenant_id = oi.tenant_id
    WHERE o.venue_id <> m.venue_id

    UNION ALL
    SELECT 'department_ticket -> tenant venue', t.id::text
    FROM department_ticket t
    LEFT JOIN location l ON l.id = t.venue_id AND l.tenant_id = t.tenant_id
    WHERE l.id IS NULL

    UNION ALL
    SELECT 'department_ticket -> same-venue order', t.id::text
    FROM department_ticket t
    LEFT JOIN customer_order o
      ON o.id = t.order_id AND o.tenant_id = t.tenant_id AND o.venue_id = t.venue_id
    WHERE o.id IS NULL

    UNION ALL
    SELECT 'ticket_item -> tenant ticket', ti.id::text
    FROM ticket_item ti
    LEFT JOIN department_ticket t ON t.id = ti.ticket_id AND t.tenant_id = ti.tenant_id
    WHERE t.id IS NULL

    UNION ALL
    SELECT 'ticket_item -> tenant order item', ti.id::text
    FROM ticket_item ti
    LEFT JOIN order_item oi ON oi.id = ti.order_item_id AND oi.tenant_id = ti.tenant_id
    WHERE oi.id IS NULL

    UNION ALL
    SELECT 'ticket_item -> same-order item', ti.id::text
    FROM ticket_item ti
    JOIN department_ticket t ON t.id = ti.ticket_id AND t.tenant_id = ti.tenant_id
    JOIN order_item oi ON oi.id = ti.order_item_id AND oi.tenant_id = ti.tenant_id
    WHERE t.order_id <> oi.order_id

    UNION ALL
    SELECT 'staff_department -> tenant user', sd.user_id::text
    FROM staff_department sd
    LEFT JOIN app_user u ON u.id = sd.user_id AND u.tenant_id = sd.tenant_id
    WHERE u.id IS NULL

    UNION ALL
    SELECT 'payment -> tenant venue', p.id::text
    FROM payment p
    LEFT JOIN location l ON l.id = p.venue_id AND l.tenant_id = p.tenant_id
    WHERE l.id IS NULL

    UNION ALL
    SELECT 'payment -> same-venue session', p.id::text
    FROM payment p
    LEFT JOIN customer_session s
      ON s.id = p.session_id AND s.tenant_id = p.tenant_id AND s.venue_id = p.venue_id
    WHERE s.id IS NULL

    UNION ALL
    SELECT 'payment_order_link -> tenant payment', pol.payment_id::text
    FROM payment_order_link pol
    LEFT JOIN payment p ON p.id = pol.payment_id AND p.tenant_id = pol.tenant_id
    WHERE p.id IS NULL

    UNION ALL
    SELECT 'payment_order_link -> tenant order', pol.order_id::text
    FROM payment_order_link pol
    LEFT JOIN customer_order o ON o.id = pol.order_id AND o.tenant_id = pol.tenant_id
    WHERE o.id IS NULL

    UNION ALL
    SELECT 'payment_order_link -> same-venue/session order', pol.order_id::text
    FROM payment_order_link pol
    JOIN payment p ON p.id = pol.payment_id AND p.tenant_id = pol.tenant_id
    JOIN customer_order o ON o.id = pol.order_id AND o.tenant_id = pol.tenant_id
    WHERE p.venue_id <> o.venue_id OR p.session_id <> o.session_id

    UNION ALL
    SELECT 'refund -> tenant venue', f.id::text
    FROM refund f
    LEFT JOIN location l ON l.id = f.venue_id AND l.tenant_id = f.tenant_id
    WHERE l.id IS NULL

    UNION ALL
    SELECT 'refund -> same-venue payment', f.id::text
    FROM refund f
    LEFT JOIN payment p
      ON p.id = f.payment_id AND p.tenant_id = f.tenant_id AND p.venue_id = f.venue_id
    WHERE p.id IS NULL

    UNION ALL
    SELECT 'refund -> tenant requester', f.id::text
    FROM refund f
    LEFT JOIN app_user u ON u.id = f.requested_by AND u.tenant_id = f.tenant_id
    WHERE u.id IS NULL

    UNION ALL
    SELECT 'receipt_counter -> tenant venue',
           rc.tenant_id::text || '/' || rc.venue_id::text || '/' || rc.day::text
    FROM receipt_counter rc
    LEFT JOIN location l ON l.id = rc.venue_id AND l.tenant_id = rc.tenant_id
    WHERE l.id IS NULL

    UNION ALL
    SELECT 'receipt -> tenant venue', r.id::text
    FROM receipt r
    LEFT JOIN location l ON l.id = r.venue_id AND l.tenant_id = r.tenant_id
    WHERE l.id IS NULL

    UNION ALL
    SELECT 'receipt -> same-venue session', r.id::text
    FROM receipt r
    LEFT JOIN customer_session s
      ON s.id = r.session_id AND s.tenant_id = r.tenant_id AND s.venue_id = r.venue_id
    WHERE s.id IS NULL

    UNION ALL
    SELECT 'receipt -> tenant payment', r.id::text
    FROM receipt r
    LEFT JOIN payment p ON p.id = r.payment_id AND p.tenant_id = r.tenant_id
    WHERE r.payment_id IS NOT NULL AND p.id IS NULL

    UNION ALL
    SELECT 'receipt -> payment venue/session', r.id::text
    FROM receipt r
    JOIN payment p ON p.id = r.payment_id AND p.tenant_id = r.tenant_id
    WHERE r.payment_id IS NOT NULL AND (p.venue_id <> r.venue_id OR p.session_id <> r.session_id)

    UNION ALL
    SELECT 'receipt -> tenant refund', r.id::text
    FROM receipt r
    LEFT JOIN refund f ON f.id = r.refund_id AND f.tenant_id = r.tenant_id
    WHERE r.refund_id IS NOT NULL AND f.id IS NULL

    UNION ALL
    SELECT 'receipt -> refund payment venue/session', r.id::text
    FROM receipt r
    JOIN refund f ON f.id = r.refund_id AND f.tenant_id = r.tenant_id
    JOIN payment p ON p.id = f.payment_id AND p.tenant_id = f.tenant_id
    WHERE r.refund_id IS NOT NULL AND (p.venue_id <> r.venue_id OR p.session_id <> r.session_id)

    UNION ALL
    SELECT 'notification -> tenant venue', n.id::text
    FROM notification n
    LEFT JOIN location l ON l.id = n.venue_id AND l.tenant_id = n.tenant_id
    WHERE l.id IS NULL

    UNION ALL
    SELECT 'notification_read -> tenant notification',
           nr.notification_id::text || '/' || nr.user_id::text
    FROM notification_read nr
    LEFT JOIN notification n ON n.id = nr.notification_id AND n.tenant_id = nr.tenant_id
    WHERE n.id IS NULL

    UNION ALL
    SELECT 'notification_read -> tenant user',
           nr.notification_id::text || '/' || nr.user_id::text
    FROM notification_read nr
    LEFT JOIN app_user u ON u.id = nr.user_id AND u.tenant_id = nr.tenant_id
    WHERE u.id IS NULL

    UNION ALL
    SELECT 'location_setting -> tenant location',
           ls.tenant_id::text || '/' || ls.location_id::text
    FROM location_setting ls
    LEFT JOIN location l ON l.id = ls.location_id AND l.tenant_id = ls.tenant_id
    WHERE l.id IS NULL

    UNION ALL
    SELECT 'feature_flag -> tenant location',
           ff.tenant_id::text || '/' || ff.location_id::text || '/' || ff.flag
    FROM feature_flag ff
    LEFT JOIN location l ON l.id = ff.location_id AND l.tenant_id = ff.tenant_id
    WHERE l.id IS NULL

    UNION ALL
    SELECT 'feature_flag -> tenant user or platform admin',
           ff.tenant_id::text || '/' || ff.location_id::text || '/' || ff.flag
    FROM feature_flag ff
    JOIN app_user u ON u.id = ff.changed_by
    WHERE ff.changed_by IS NOT NULL
      AND u.tenant_id IS DISTINCT FROM ff.tenant_id
      AND NOT (u.tenant_id IS NULL AND u.role = 'PLATFORM_ADMIN')

    UNION ALL
    SELECT 'ai_suggestion -> tenant venue', a.id::text
    FROM ai_suggestion a
    LEFT JOIN location l ON l.id = a.venue_id AND l.tenant_id = a.tenant_id
    WHERE l.id IS NULL

    UNION ALL
    SELECT 'stock_level -> tenant menu item',
           sl.tenant_id::text || '/' || sl.menu_item_id::text
    FROM stock_level sl
    LEFT JOIN menu_item m ON m.id = sl.menu_item_id AND m.tenant_id = sl.tenant_id
    WHERE m.id IS NULL

    UNION ALL
    SELECT 'app_user -> tenant organisation', u.id::text
    FROM app_user u
    LEFT JOIN organisation o ON o.id = u.organisation_id AND o.tenant_id = u.tenant_id
    WHERE u.tenant_id IS NOT NULL AND u.organisation_id IS NOT NULL AND o.id IS NULL

    UNION ALL
    SELECT 'app_user -> tenant/organisation location', u.id::text
    FROM app_user u
    LEFT JOIN location l
      ON l.id = u.location_id AND l.tenant_id = u.tenant_id
     AND (u.organisation_id IS NULL OR l.organisation_id = u.organisation_id)
    WHERE u.tenant_id IS NOT NULL AND u.location_id IS NOT NULL AND l.id IS NULL

    UNION ALL
    SELECT 'app_user -> same-location department', u.id::text
    FROM app_user u
    LEFT JOIN department d
      ON d.id = u.department_id AND d.tenant_id = u.tenant_id AND d.location_id = u.location_id
    WHERE u.tenant_id IS NOT NULL AND u.department_id IS NOT NULL AND d.id IS NULL

    UNION ALL
    SELECT 'payment -> tenant settlement actor', p.id::text
    FROM payment p
    JOIN app_user u ON u.id = p.settled_by
    WHERE p.settled_by IS NOT NULL AND (u.tenant_id IS NULL OR u.tenant_id <> p.tenant_id)

    UNION ALL
    SELECT 'refund -> tenant decision actor', f.id::text
    FROM refund f
    JOIN app_user u ON u.id = f.decided_by
    WHERE f.decided_by IS NOT NULL AND (u.tenant_id IS NULL OR u.tenant_id <> f.tenant_id)

    UNION ALL
    SELECT 'order_status_history -> tenant staff actor', h.id::text
    FROM order_status_history h
    JOIN app_user u ON u.id = h.actor_id
    WHERE h.actor_type = 'STAFF' AND h.actor_id IS NOT NULL
      AND (u.tenant_id IS NULL OR u.tenant_id <> h.tenant_id)

    UNION ALL
    SELECT 'customer_order status IN_PREPARATION', o.id::text
    FROM customer_order o
    WHERE o.status = 'IN_PREPARATION'

    UNION ALL
    SELECT 'order_status_history from_status IN_PREPARATION', h.id::text
    FROM order_status_history h
    WHERE h.from_status = 'IN_PREPARATION'

    UNION ALL
    SELECT 'order_status_history to_status IN_PREPARATION', h.id::text
    FROM order_status_history h
    WHERE h.to_status = 'IN_PREPARATION'
) AS preflight_results
ORDER BY relationship, record_id;
