package com.venuenexus.orders.adapter;

import com.venuenexus.port.CartPort;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.util.Objects;
import java.util.UUID;

/**
 * JDBC implementation of {@link CartPort} clearing {@code cart_item} and {@code server_side_cart}
 * within the caller's tenant and session scope.
 */
public class JdbcCartAdapter implements CartPort {

    private final JdbcTemplate jdbcTemplate;

    public JdbcCartAdapter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate, "jdbcTemplate must not be null");
    }

    @Override
    @Transactional
    public void clear(UUID tenantId, UUID sessionId) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(sessionId, "sessionId must not be null");

        if (!hasCartTables()) {
            return;
        }

        jdbcTemplate.update("""
                DELETE FROM cart_item
                WHERE tenant_id = ?
                  AND cart_id IN (
                      SELECT id FROM server_side_cart WHERE tenant_id = ? AND session_id = ?
                  )
                """, tenantId, tenantId, sessionId);

        jdbcTemplate.update("""
                UPDATE server_side_cart
                SET subtotal_paise = 0, version = version + 1, updated_at = CURRENT_TIMESTAMP
                WHERE tenant_id = ? AND session_id = ?
                """, tenantId, sessionId);
    }

    private boolean hasCartTables() {
        Boolean exists = jdbcTemplate.execute((ConnectionCallback<Boolean>) conn -> {
            var meta = conn.getMetaData();
            for (String candidate : new String[]{"server_side_cart", "SERVER_SIDE_CART"}) {
                try (ResultSet rs = meta.getTables(null, null, candidate, new String[]{"TABLE"})) {
                    if (rs.next()) {
                        return true;
                    }
                }
            }
            return false;
        });
        return Boolean.TRUE.equals(exists);
    }
}
