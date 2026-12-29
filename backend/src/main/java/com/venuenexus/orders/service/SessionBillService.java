package com.venuenexus.orders.service;

import com.venuenexus.port.SessionBillPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import java.util.UUID;

public class SessionBillService implements SessionBillPort {
    private final JdbcTemplate sql;

    SessionBillService(JdbcTemplate sql) { this.sql = sql; }

    @Override
    @Transactional(readOnly = true)
    public long outstanding(UUID tenantId, UUID sessionId) {
        if (tenantId == null || sessionId == null) throw new IllegalArgumentException("Missing session scope");
        return sql.queryForObject("""
            select coalesce(sum(greatest(0,o.total_paise-coalesce((
                select sum(l.amount_paise) from payment_order_link l join payment p
                on p.id=l.payment_id and p.tenant_id=l.tenant_id
                where l.order_id=o.id and l.tenant_id=o.tenant_id and p.venue_id=o.venue_id
                and p.session_id=o.session_id and p.status='PAID'),0))),0)
            from customer_order o join customer_session s on s.id=o.session_id
            and s.tenant_id=o.tenant_id and s.venue_id=o.venue_id
            where o.tenant_id=? and o.session_id=? and o.status not in ('CANCELLED','REJECTED')
            """,Long.class,tenantId,sessionId);
    }
}
