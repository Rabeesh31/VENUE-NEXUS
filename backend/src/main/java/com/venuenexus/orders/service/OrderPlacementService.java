package com.venuenexus.orders.service;

import com.venuenexus.common.filter.TraceIdFilter;
import com.venuenexus.session.service.PaymentInFlightGuard;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.access.prepost.PreAuthorize;
import java.sql.Timestamp;
import java.util.*;

import static com.venuenexus.orders.service.Orders.*;

/** Phase 1's cart checkout adapted to the Phase 2 JDBC schema and Phase 3 session lock. */
public class OrderPlacementService {
    private final JdbcTemplate sql;
    private final JdbcOrderStore store;
    private final PaymentInFlightGuard guard;

    OrderPlacementService(JdbcTemplate sql, JdbcOrderStore store, PaymentInFlightGuard guard) {
        this.sql = sql;
        this.store = store;
        this.guard = guard;
    }

    public record Line(UUID menuItemId, int quantity, String notes) {}
    public record Result(UUID orderId, Status status, long totalPaise, String currency) {}
    private record Price(String name, long paise, String department, String currency, boolean available) {}

    @Transactional
    @PreAuthorize("isAuthenticated() and @orderAccess.allows(#p0, 'PLACE')")
    public Result place(Caller caller, String key, List<Line> lines) {
        if (caller.actor()!=Actor.CUSTOMER || caller.readOnly()) throw Failure.forbidden();
        if (key==null || key.isBlank()) throw new Failure(400,"IDEMPOTENCY_KEY_REQUIRED","Idempotency-Key required");
        try {
            if (!UUID.fromString(key).toString().equalsIgnoreCase(key)) throw Failure.invalid();
        } catch (IllegalArgumentException e) { throw Failure.invalid(); }
        if (lines==null || lines.isEmpty()) throw Failure.invalid();
        var requested = new TreeMap<UUID,Line>();
        for (var line : lines) {
            if (line==null || line.menuItemId()==null || line.quantity()<1 || line.quantity()>20
                    || (line.notes()!=null && line.notes().length()>200)
                    || requested.put(line.menuItemId(),line)!=null) throw Failure.invalid();
        }
        UUID tenant=caller.scope().tenantId(), venue=caller.scope().venueId(), session=caller.id();
        guard.guardNewOrder(tenant,session);
        var existing = sql.queryForList("""
            select id from customer_order where tenant_id=? and venue_id=? and session_id=? and idempotency_key=?
            """,UUID.class,tenant,venue,session,key);
        if (!existing.isEmpty()) {
            var previous = store.find(caller.scope(),existing.getFirst()).orElseThrow(Failure::missing);
            var original = previous.items().stream().map(i -> new Line(i.menuItemId(),i.quantity(),i.notes())).toList();
            if (!matches(requested,original)) throw new Failure(409,"CONFLICT_DUPLICATE","Key reused with different items");
            return result(previous);
        }
        UUID cart = sql.queryForList("""
            select id from server_side_cart where tenant_id=? and venue_id=? and session_id=? for update
            """,UUID.class,tenant,venue,session).stream().findFirst().orElseThrow(OrderPlacementService::empty);
        var saved = sql.query("""
            select menu_item_id,quantity,notes from cart_item where tenant_id=? and cart_id=? for update
            """,(rs,n)->new Line(rs.getObject(1,UUID.class),rs.getInt(2),rs.getString(3)),tenant,cart);
        if (saved.isEmpty()) throw empty();
        if (!matches(requested,saved)) throw new Failure(409,"CONFLICT_DUPLICATE","Cart changed. Refresh before ordering.");
        UUID id=UUID.randomUUID();
        long total=0;
        var prices = new HashMap<UUID,Price>();
        for (var line : requested.values()) {
            var price = sql.query("""
                select name,price_paise,department,currency,available from menu_item
                where tenant_id=? and venue_id=? and id=? for share
                """,(rs,n)->new Price(rs.getString(1),rs.getLong(2),rs.getString(3),rs.getString(4),rs.getBoolean(5)),
                    tenant,venue,line.menuItemId()).stream().findFirst().orElseThrow(Failure::missing);
            if (!price.available()) throw new Failure(409,"MENU_ITEM_UNAVAILABLE","Menu item unavailable");
            if (!"INR".equals(price.currency())) throw Failure.invalid();
            total=Math.addExact(total,Math.multiplyExact(price.paise(),line.quantity()));
            prices.put(line.menuItemId(),price);
        }
        store.invalidateCheckout(tenant, session);
        sql.update("""
            insert into customer_order(id,tenant_id,venue_id,session_id,order_number,total_paise,idempotency_key)
            values(?,?,?,?,?,?,?)
            """,id,tenant,venue,session,"A-"+id.toString().substring(0,8).toUpperCase(Locale.ROOT),total,key);
        for (var line : requested.values()) {
            var p=prices.get(line.menuItemId());
            sql.update("""
                insert into order_item(tenant_id,order_id,menu_item_id,name_snapshot,unit_price_paise,
                  quantity,line_total_paise,department_snapshot,notes) values(?,?,?,?,?,?,?,?,?)
                """,tenant,id,line.menuItemId(),p.name(),p.paise(),line.quantity(),
                    p.paise()*line.quantity(),p.department(),line.notes());
        }
        sql.update("delete from cart_item where tenant_id=? and cart_id=?",tenant,cart);
        sql.update("update server_side_cart set subtotal_paise=0,version=version+1,updated_at=now() where tenant_id=? and id=?",
                tenant,cart);
        var order=store.find(caller.scope(),id).orElseThrow(Failure::missing);
        store.publish(caller,order,new Event("order.placed",id,null,"PLACED"),
                TraceIdFilter.getCurrentTraceId(),Timestamp.from(order.placedAt()));
        return result(order);
    }

    private static boolean matches(Map<UUID,Line> requested,List<Line> items) {
        return items.size()==requested.size() && items.stream().allMatch(i->i.equals(requested.get(i.menuItemId())));
    }

    private static Result result(Order o) { return new Result(o.orderId(),Status.PLACED,o.totalPaise(),o.currency()); }
    private static Failure empty() { return new Failure(409,"CART_EMPTY","Cart has no items"); }
}
