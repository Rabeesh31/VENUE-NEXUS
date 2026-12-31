package com.venuenexus.orders.service;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.*;

import static com.venuenexus.orders.service.Orders.*;

/** Load the order page and its children in bounded queries, never by an unscoped ID. */
final class OrderQueries {
    private final NamedParameterJdbcTemplate sql;

    OrderQueries(JdbcTemplate jdbc) { sql = new NamedParameterJdbcTemplate(jdbc); }

    private static Status status(String value) {
        if (value == null) return null;
        return "IN_PREPARATION".equals(value) ? Status.PREPARING : Status.valueOf(value);
    }

    private static final String HEADER = """
        select o.*,r.display_name,
          (s.ended_at is not null or s.state in ('CLOSED','ENDED_MANUAL','ENDED_PAID','EXPIRED','REVOKED')) closed,
          pay.id payment_id, pay.status payment_status, pay.covered >= o.total_paise fully_covered,
          exists(select 1 from payment p where p.tenant_id=o.tenant_id and p.venue_id=o.venue_id
                 and p.session_id=o.session_id and p.status='PROCESSING') processing,
          (select a.suggestion->>'label' from ai_suggestion a join feature_flag f
           on f.tenant_id=a.tenant_id and f.location_id=a.venue_id and f.flag='ai.routing' and f.enabled
           where a.tenant_id=o.tenant_id and a.venue_id=o.venue_id and a.subject_id=o.id
           and a.feature='ROUTING' order by a.created_at desc limit 1) ai_label
        from customer_order o
        join customer_session s on s.tenant_id=o.tenant_id and s.venue_id=o.venue_id and s.id=o.session_id
        join resource r on r.tenant_id=o.tenant_id and r.location_id=o.venue_id and r.id=s.resource_id
        left join lateral (
          select p.id,p.status,sum(l.amount_paise) filter (where p.status='PAID') over () covered
          from payment_order_link l join payment p
          on p.id=l.payment_id and p.tenant_id=l.tenant_id
          where l.tenant_id=o.tenant_id and l.order_id=o.id and p.venue_id=o.venue_id
            and p.session_id=o.session_id and p.status in ('PAID','PROCESSING')
          order by (p.status='PAID') desc,p.created_at desc limit 1
        ) pay on true
        where o.tenant_id=:tenant and o.venue_id=:venue
        """;

    List<Order> load(Scope scope, UUID id, UUID session, Status filter) {
        return load(scope, id, session, filter, null, null);
    }

    List<Order> queueOrders(Caller caller, Instant since) {
        if (!caller.allDepartments() && caller.departments().isEmpty()) return List.of();
        return load(caller.scope(), null, null, null, caller, since);
    }

    private List<Order> load(Scope scope, UUID id, UUID session, Status filter, Caller queue, Instant since) {
        var params = new MapSqlParameterSource("tenant", scope.tenantId()).addValue("venue", scope.venueId());
        String query = HEADER;
        if (queue != null) {
            params.addValue("since", java.sql.Timestamp.from(since));
            query += """
                and exists (select 1 from department_ticket q
                    where q.tenant_id=o.tenant_id and q.venue_id=o.venue_id and q.order_id=o.id
                    and ((q.status='CANCELLED' and q.status_changed_at>:since)
                      or (q.status<>'CANCELLED' and o.status in ('ACCEPTED','PREPARING','IN_PREPARATION','READY')))
                """;
            if (!queue.allDepartments()) {
                query += " and q.department in (:departments)";
                params.addValue("departments",queue.departments());
            }
            query += ")";
        }
        if (id != null) {
            query += " and o.id=:id";
            params.addValue("id", id);
        }
        if (session != null) {
            query += " and o.session_id=:session";
            params.addValue("session", session);
        }
        if (filter != null) {
            query += filter == Status.PREPARING ? " and o.status in ('PREPARING','IN_PREPARATION')" : " and o.status=:status";
            params.addValue("status", filter.name());
        }
        var headers = sql.query(query + " order by o.placed_at desc,o.id", params, (rs, i) -> header(scope, rs));
        if (headers.isEmpty()) return List.of();
        params.addValue("ids", headers.stream().map(Order::orderId).toList());
        Map<UUID,List<Item>> items = new HashMap<>(), linked = new HashMap<>();
        Map<UUID,List<History>> history = new HashMap<>();
        Map<UUID,List<Ticket>> tickets = new HashMap<>();
        sql.query("""
                select i.*,coalesce(nullif(trim(i.department_snapshot),''),m.department) station,t.id ticket
                from order_item i join menu_item m on m.id=i.menu_item_id and m.tenant_id=i.tenant_id
                and m.venue_id=:venue
                left join ticket_item l on l.order_item_id=i.id and l.tenant_id=i.tenant_id
                left join department_ticket t on t.id=l.ticket_id and t.order_id=i.order_id
                and t.tenant_id=i.tenant_id and t.venue_id=:venue
                where i.tenant_id=:tenant and i.order_id in (:ids) order by i.created_at,i.id
                """, params, rs -> {
            var item = new Item(uuid(rs,"id"), uuid(rs,"menu_item_id"), rs.getString("station"),
                    rs.getString("name_snapshot"), rs.getInt("quantity"), rs.getString("notes"));
            items.computeIfAbsent(uuid(rs,"order_id"), k -> new ArrayList<>()).add(item);
            UUID ticket = uuid(rs,"ticket");
            if (ticket != null) linked.computeIfAbsent(ticket, k -> new ArrayList<>()).add(item);
        });
        sql.query("""
                select * from department_ticket where tenant_id=:tenant and venue_id=:venue
                and order_id in (:ids) order by created_at,department
                """, params, rs -> {
            UUID ticket = uuid(rs,"id");
            tickets.computeIfAbsent(uuid(rs,"order_id"), k -> new ArrayList<>()).add(
                    new Ticket(ticket, rs.getString("department"), Stage.valueOf(rs.getString("status")),
                            time(rs,"created_at"), time(rs,"status_changed_at"), linked.getOrDefault(ticket,List.of())));
        });
        if (queue == null) sql.query("""
                select * from order_status_history where tenant_id=:tenant and order_id in (:ids)
                order by change_seq
                """, params, rs -> {
            history.computeIfAbsent(uuid(rs,"order_id"), k -> new ArrayList<>()).add(
                    new History(status(rs.getString("from_status")), status(rs.getString("to_status")),
                            Actor.valueOf(rs.getString("actor_type")), uuid(rs,"actor_id"),
                            rs.getString("reason"), time(rs,"created_at")));
        });
        return headers.stream().map(h -> new Order(scope, h.sessionId(), h.orderId(), h.orderNumber(),
                h.resource(), h.version(), h.status(), h.totalPaise(), h.currency(),
                items.getOrDefault(h.orderId(), List.of()), tickets.getOrDefault(h.orderId(), List.of()),
                history.getOrDefault(h.orderId(), List.of()), h.payment(), h.sessionClosed(), h.paymentInFlight(),
                h.placedAt(), h.updatedAt(), h.aiSuggestion())).toList();
    }

    private static Order header(Scope scope, ResultSet rs) throws SQLException {
        String payment = rs.getString("payment_status");
        return new Order(scope, uuid(rs,"session_id"), uuid(rs,"id"), rs.getString("order_number"),
                rs.getString("display_name"), rs.getLong("version"), status(rs.getString("status")),
                rs.getLong("total_paise"), rs.getString("currency"), List.of(), List.of(), List.of(),
                new Payment(payment == null ? PaymentStatus.UNPAID : PaymentStatus.valueOf(payment),
                        uuid(rs,"payment_id"),rs.getBoolean("fully_covered")), rs.getBoolean("closed"), rs.getBoolean("processing"),
                time(rs,"placed_at"), time(rs,"updated_at"), rs.getString("ai_label"));
    }

    private static UUID uuid(ResultSet rs, String name) throws SQLException { return rs.getObject(name, UUID.class); }
    private static Instant time(ResultSet rs, String name) throws SQLException { return rs.getTimestamp(name).toInstant(); }
}
