package com.venuenexus.orders.service;

import org.springframework.jdbc.core.JdbcTemplate;
import java.util.*;
import static com.venuenexus.orders.service.Orders.*;

final class OrderInventory {
    private final JdbcTemplate sql;

    OrderInventory(JdbcTemplate sql) { this.sql = sql; }

    List<Stock> list(Scope scope) {
        return sql.query("""
            select s.menu_item_id,s.quantity from stock_level s join menu_item m
            on m.id=s.menu_item_id and m.tenant_id=s.tenant_id
            where s.tenant_id=? and m.venue_id=? order by s.menu_item_id
            """, (rs,n) -> new Stock(rs.getObject(1,UUID.class),rs.getInt(2)), scope.tenantId(),scope.venueId());
    }

    private void lock(Scope scope, UUID id) {
        if (sql.queryForList("select id from menu_item where tenant_id=? and venue_id=? and id=? for update",
                UUID.class,scope.tenantId(),scope.venueId(),id).isEmpty()) throw Failure.missing();
    }

    void limit(Scope scope, UUID id, Integer quantity) {
        lock(scope,id);
        if (quantity == null) {
            sql.update("delete from stock_level where tenant_id=? and menu_item_id=?",scope.tenantId(),id);
            sql.update("delete from order_stock_reservation where tenant_id=? and menu_item_id=?",scope.tenantId(),id);
        } else {
            sql.update("""
                insert into stock_level(tenant_id,menu_item_id,quantity) values(?,?,?)
                on conflict(tenant_id,menu_item_id) do update set quantity=excluded.quantity,updated_at=now()
                """,scope.tenantId(),id,quantity);
        }
        availability(scope,id,quantity == null || quantity > 0);
    }

    private void availability(Scope scope, UUID id, boolean available) {
        sql.update("update menu_item set available=?,updated_at=now() where tenant_id=? and venue_id=? and id=?",
                available,scope.tenantId(),scope.venueId(),id);
    }

    void apply(Order order, OrderStore.StockAction action) {
        if (action == OrderStore.StockAction.NONE) return;
        Scope scope = order.scope();
        UUID tenant = scope.tenantId();
        var current = new HashMap<UUID,Integer>();
        // Lock menu rows even for unlimited items to serialize changes to the tracking flag.
        for (UUID id : order.items().stream().map(Item::menuItemId).distinct().sorted().toList()) {
            lock(scope,id);
            sql.queryForList("select quantity from stock_level where tenant_id=? and menu_item_id=? for update",
                    Integer.class,tenant,id).forEach(q -> current.put(id,q));
        }
        Map<UUID,Integer> after;
        if (action == OrderStore.StockAction.RESERVE) {
            var reservation = StockLedger.reserve(current,order.items());
            reservation.reserved().forEach((id,qty) -> sql.update("""
                insert into order_stock_reservation(tenant_id,order_id,menu_item_id,quantity) values(?,?,?,?)
                """,tenant,order.orderId(),id,qty));
            after = reservation.remaining();
        } else {
            var reserved = new HashMap<UUID,Integer>();
            sql.query("""
                delete from order_stock_reservation where tenant_id=? and order_id=?
                returning menu_item_id,quantity
                """, rs -> { reserved.put(rs.getObject(1,UUID.class),rs.getInt(2)); },tenant,order.orderId());
            after = StockLedger.restore(current,reserved);
        }
        after.forEach((id,qty) -> {
            if (qty.equals(current.get(id))) return;
            sql.update("update stock_level set quantity=?,updated_at=now() where tenant_id=? and menu_item_id=?",
                    qty,tenant,id);
            if (qty == 0 || current.get(id) == 0) availability(scope,id,qty > 0);
        });
    }
}
