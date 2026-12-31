package com.venuenexus.orders.adapter;

import com.venuenexus.port.OrderBillingQueryPort;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * JDBC query adapter implementing {@link OrderBillingQueryPort} against V010/V012 order tables.
 * Safely returns empty results when order tables are not provisioned in lightweight test contexts.
 */
@Component
public class JdbcOrderBillingQueryAdapter implements OrderBillingQueryPort {

    private final JdbcTemplate jdbcTemplate;

    public JdbcOrderBillingQueryAdapter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate, "jdbcTemplate must not be null");
    }

    @Override
    @Transactional(readOnly = true)
    public List<BillableOrder> findBillableOrders(UUID tenantId, UUID venueId, UUID sessionId) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(venueId, "venueId must not be null");
        Objects.requireNonNull(sessionId, "sessionId must not be null");

        if (!hasTables("customer_order", "payment_order_link", "payment")) {
            return List.of();
        }

        return jdbcTemplate.query("""
                        SELECT o.id AS order_id,
                               o.order_number AS order_number,
                               o.total_paise AS total_paise,
                               o.created_at AS created_at,
                               COALESCE((
                                   SELECT SUM(l.amount_paise)
                                   FROM payment_order_link l
                                   JOIN payment p ON p.id = l.payment_id AND p.tenant_id = l.tenant_id
                                   WHERE l.order_id = o.id
                                     AND l.tenant_id = o.tenant_id
                                     AND p.venue_id = o.venue_id
                                     AND p.session_id = o.session_id
                                     AND p.status = 'PAID'
                               ), 0) AS paid_paise
                        FROM customer_order o
                        WHERE o.tenant_id = ?
                          AND o.venue_id = ?
                          AND o.session_id = ?
                          AND o.status NOT IN ('CANCELLED', 'REJECTED')
                        ORDER BY o.created_at ASC, o.id ASC
                        """,
                (rs, rowNum) -> {
                    long total = rs.getLong("total_paise");
                    long paid = rs.getLong("paid_paise");
                    long unpaid = Math.max(0L, total - paid);
                    Timestamp ts = rs.getTimestamp("created_at");
                    Instant createdAt = ts != null ? ts.toInstant() : Instant.EPOCH;
                    return new BillableOrder(
                            rs.getObject("order_id", UUID.class),
                            rs.getInt("order_number"),
                            total,
                            paid,
                            unpaid,
                            createdAt
                    );
                },
                tenantId,
                venueId,
                sessionId
        );
    }

    @Override
    @Transactional(readOnly = true)
    public List<ReceiptLineItem> findReceiptLineItems(UUID tenantId, UUID paymentId, UUID sessionId) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(paymentId, "paymentId must not be null");
        Objects.requireNonNull(sessionId, "sessionId must not be null");

        if (!hasTables("order_item", "customer_order", "payment_order_link")) {
            return List.of();
        }

        List<ReceiptLineItem> linkedItems = jdbcTemplate.query("""
                        SELECT oi.name_snapshot AS item_name,
                               SUM(oi.quantity) AS total_qty,
                               oi.unit_price_paise AS unit_price_paise,
                               SUM(oi.line_total_paise) AS total_line_paise
                        FROM payment_order_link pol
                        JOIN customer_order o
                          ON o.id = pol.order_id AND o.tenant_id = pol.tenant_id
                        JOIN order_item oi
                          ON oi.order_id = o.id AND oi.tenant_id = o.tenant_id
                        WHERE pol.tenant_id = ?
                          AND pol.payment_id = ?
                          AND o.session_id = ?
                        GROUP BY oi.name_snapshot, oi.unit_price_paise
                        ORDER BY oi.name_snapshot ASC
                        """,
                (rs, rowNum) -> new ReceiptLineItem(
                        rs.getString("item_name"),
                        rs.getInt("total_qty"),
                        rs.getLong("unit_price_paise"),
                        rs.getLong("total_line_paise")
                ),
                tenantId,
                paymentId,
                sessionId
        );
        if (!linkedItems.isEmpty()) {
            return linkedItems;
        }

        return jdbcTemplate.query("""
                        SELECT oi.name_snapshot AS item_name,
                               oi.quantity AS total_qty,
                               oi.unit_price_paise AS unit_price_paise,
                               oi.line_total_paise AS total_line_paise
                        FROM customer_order o
                        JOIN order_item oi
                          ON oi.order_id = o.id AND oi.tenant_id = o.tenant_id
                        WHERE o.tenant_id = ?
                          AND o.session_id = ?
                          AND o.status NOT IN ('CANCELLED', 'REJECTED')
                        ORDER BY o.created_at ASC, oi.id ASC
                        """,
                (rs, rowNum) -> new ReceiptLineItem(
                        rs.getString("item_name"),
                        rs.getInt("total_qty"),
                        rs.getLong("unit_price_paise"),
                        rs.getLong("total_line_paise")
                ),
                tenantId,
                sessionId
        );
    }

    private boolean hasTables(String... tableNames) {
        Boolean present = jdbcTemplate.execute((ConnectionCallback<Boolean>) connection -> {
            DatabaseMetaData metaData = connection.getMetaData();
            for (String table : tableNames) {
                if (!tableExists(metaData, table)) {
                    return false;
                }
            }
            return true;
        });
        return Boolean.TRUE.equals(present);
    }

    private static boolean tableExists(DatabaseMetaData metaData, String tableName) throws java.sql.SQLException {
        for (String candidate : List.of(tableName, tableName.toUpperCase(Locale.ROOT))) {
            try (ResultSet rs = metaData.getTables(null, null, candidate, new String[]{"TABLE"})) {
                if (rs.next()) {
                    return true;
                }
            }
        }
        return false;
    }
}
