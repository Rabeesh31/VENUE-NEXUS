package com.venuenexus.orders.service;

import com.venuenexus.audit.model.AuditEvent;
import com.venuenexus.audit.model.AuditEventType;
import com.venuenexus.audit.service.AuditLogService;
import com.venuenexus.common.filter.TraceIdFilter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import java.sql.Timestamp;
import java.util.*;

import static com.venuenexus.orders.service.Orders.*;

@Transactional
public class JdbcOrderStore implements OrderStore {
    private final JdbcTemplate sql;
    private final AuditLogService audit;
    private final OrderQueries queries;
    private final OrderInventory inventory;

    private final com.venuenexus.port.CheckoutInvalidationPort payments;

    public JdbcOrderStore(JdbcTemplate sql, AuditLogService audit,
                          com.venuenexus.port.CheckoutInvalidationPort payments) {
        this.payments = Objects.requireNonNull(payments);
        this.sql = sql;
        this.audit = audit;
        this.queries = new OrderQueries(sql);
        this.inventory = new OrderInventory(sql);
    }

    public void invalidateCheckout(UUID tenant, UUID session) {
        payments.invalidateCreated(tenant, session);
    }

    public Optional<UUID> sessionForOrder(Scope s, UUID id) {
        return sql.queryForList("select session_id from customer_order where tenant_id=? and venue_id=? and id=?",
                UUID.class,s.tenantId(),s.venueId(),id).stream().findFirst();
    }

    public Optional<Order> find(Scope s, UUID id) {
        return queries.load(s,Objects.requireNonNull(id),null,null).stream().findFirst();
    }

    public Optional<Order> byTicket(Scope s, UUID id) {
        return sql.queryForList("select order_id from department_ticket where tenant_id=? and venue_id=? and id=?",
                UUID.class,s.tenantId(),s.venueId(),id).stream().findFirst().flatMap(order -> find(s,order));
    }

    public List<Order> list(Scope s, UUID session, Status status) { return queries.load(s,null,session,status); }

    @Override
    public List<Order> queueOrders(Caller caller, java.time.Instant since) {
        return queries.queueOrders(caller, since);
    }

    public void commit(Caller caller, long expected, Order o, List<Audit> audits, List<Event> events,
                       StockAction stock) {
        if (!caller.scope().equals(o.scope()) || caller.readOnly()
                || (caller.actor() == Actor.CUSTOMER && !caller.id().equals(o.sessionId()))) throw Failure.forbidden();
        UUID tenant = o.scope().tenantId(), venue = o.scope().venueId();
        Timestamp now = Timestamp.from(o.updatedAt());
        int changes = (int) events.stream().filter(e -> e.type().equals("order.status_changed")).count();
        if (o.status() == Status.CANCELLED) invalidateCheckout(tenant, o.sessionId());
        int updated = sql.update("""
            update customer_order set status=?,version=version+1,updated_at=?,
              status_changed_at=case when ? then ? else status_changed_at end,
              rejected_reason=?,cancel_reason=?
            where tenant_id=? and venue_id=? and id=? and session_id=? and version=?
            """,o.status().name(),now,changes>0,now,o.reason(Status.REJECTED),o.reason(Status.CANCELLED),
                tenant,venue,o.orderId(),o.sessionId(),expected);
        if (updated != 1) throw Failure.conflict();
        inventory.apply(o,stock);
        for (History h : o.history().subList(o.history().size()-changes,o.history().size())) {
            sql.update("""
                insert into order_status_history(tenant_id,order_id,from_status,to_status,actor_type,actor_id,reason,created_at)
                values(?,?,?,?,?,?,?,?)
                """,tenant,o.orderId(),h.from().name(),h.to().name(),h.actorType().name(),h.actorId(),
                    h.reason(),Timestamp.from(h.at()));
        }
        for (Ticket t : o.tickets()) {
            if (o.status() == Status.ACCEPTED) {
                sql.update("""
                    insert into department_ticket(id,tenant_id,venue_id,order_id,department,status,resource_name,created_at,status_changed_at)
                    values(?,?,?,?,?,?,?,?,?)
                    """,t.ticketId(),tenant,venue,o.orderId(),t.department(),t.status().name(),o.resource(),now,now);
                for (Item i : t.items()) {
                    sql.update("insert into ticket_item(tenant_id,ticket_id,order_item_id) values(?,?,?)",
                            tenant,t.ticketId(),i.orderItemId());
                }
            } else {
                sql.update("""
                    update department_ticket set status=?,status_changed_at=?,updated_at=?,version=version+1
                    where tenant_id=? and venue_id=? and order_id=? and id=? and status<>?
                    """,t.status().name(),Timestamp.from(t.updatedAt()),now,tenant,venue,o.orderId(),t.ticketId(),
                        t.status().name());
            }
        }
        String trace = TraceIdFilter.getCurrentTraceId();
        for (Audit a : audits) {
            var details = new HashMap<String,Object>();
            details.put("orderId",o.orderId().toString());
            if (a.ticketId()!=null) details.put("ticketId",a.ticketId().toString());
            if (a.reason()!=null) details.put("reason",a.reason());
            writeAudit(caller,a.type(),trace,details);
        }
        for (Event event : events) publish(caller,o,event,trace,now);
    }

    private void writeAudit(Caller caller, String type, String trace, Map<String,Object> details) {
        audit.record(AuditEvent.success(caller.scope().tenantId(),caller.actor()==Actor.STAFF ? caller.id() : null,
                AuditEventType.valueOf(type),trace,null,details));
    }

    void publish(Caller caller, Order order, Event event, String trace, Timestamp now) {
        UUID id = UUID.randomUUID();
        UUID tenant = caller.scope().tenantId(), venue = caller.scope().venueId();
        boolean ticket = event.ticketId()!=null;
        boolean placed = event.type().equals("order.placed");
        String department = ticket ? order.tickets().stream().filter(t -> t.ticketId().equals(event.ticketId()))
                .findFirst().orElseThrow().department() : null;
        UUID resource = placed ? sql.queryForObject(
                "select resource_id from customer_session where tenant_id=? and venue_id=? and id=?",
                UUID.class,tenant,venue,order.sessionId()) : null;
        sql.update("""
            insert into outbox_event(id,tenant_id,location_id,event_type,aggregate_type,aggregate_id,payload,created_at)
            values(?,?,?,?,?,?,jsonb_build_object('eventId',?::uuid,'eventType',?::text,'eventVersion',1,
              'occurredAt',?::text,'tenantId',?::uuid,'locationId',?::uuid,'traceId',?::text,
              'actor',jsonb_build_object('type',?::text,'id',?::uuid),
              'payload',jsonb_strip_nulls(jsonb_build_object('orderId',?::uuid,'ticketId',?::uuid,'status',?::text,
                'department',?::text,'sessionId',?::uuid,'totalPaise',?::bigint,'venueId',?::uuid,
                'resourceId',?::uuid,'currency',?::text,'itemCount',?::int))),?)
            """,id,tenant,venue,event.type(),ticket?"TICKET":"CUSTOMER_ORDER",
                (placed?order.sessionId():event.orderId()).toString(),id,event.type(),now.toInstant().toString(),
                tenant,venue,trace,caller.actor().name(),caller.actor()==Actor.SYSTEM?null:caller.id(),
                event.orderId(),event.ticketId(),event.status(),department,ticket?null:order.sessionId(),
                ticket?null:order.totalPaise(),placed?venue:null,resource,placed?order.currency():null,
                placed?order.items().size():null,now);
    }

    private void verifyStaff(Scope s, UUID user, boolean lock) {
        var rows = sql.queryForList("""
            select id from app_user where tenant_id=? and location_id=? and id=? and status='ACTIVE'
            """ + (lock?" for update":""),UUID.class,s.tenantId(),s.venueId(),user);
        if (rows.isEmpty()) throw Failure.missing();
    }

    public Set<String> departments(Scope s, UUID staff) {
        verifyStaff(s,staff,false);
        return Set.copyOf(sql.queryForList("select department from staff_department where tenant_id=? and user_id=?",
                String.class,s.tenantId(),staff));
    }

    public void assign(Caller caller, UUID user, Set<String> departments) {
        Scope s = caller.scope();
        verifyStaff(s,user,true);
        var valid = sql.queryForList("""
            select upper(name) from department where tenant_id=? and location_id=?
            union select department from menu_item where tenant_id=? and venue_id=?
            """,String.class,s.tenantId(),s.venueId(),s.tenantId(),s.venueId());
        if (!valid.containsAll(departments)) throw Failure.invalid();
        sql.update("delete from staff_department where tenant_id=? and user_id=?",s.tenantId(),user);
        for (String code : departments) {
            sql.update("insert into staff_department(tenant_id,user_id,department) values(?,?,?)",s.tenantId(),user,code);
        }
        writeAudit(caller,"STAFF_DEPARTMENTS_CHANGED",TraceIdFilter.getCurrentTraceId(),
                Map.of("staffId",user.toString(),"departments",String.join(",",new TreeSet<>(departments))));
    }

    public List<Stock> stock(Scope s) { return inventory.list(s); }

    public void setStock(Caller caller, Stock stock) {
        inventory.limit(caller.scope(),stock.menuItemId(),stock.quantity());
        writeAudit(caller,"STOCK_CHANGED",TraceIdFilter.getCurrentTraceId(),
                Map.of("menuItemId",stock.menuItemId().toString(),"quantity",stock.quantity()));
    }

    public void removeStockLimit(Caller caller, UUID id) {
        inventory.limit(caller.scope(),id,null);
        writeAudit(caller,"STOCK_CHANGED",TraceIdFilter.getCurrentTraceId(),
                Map.of("menuItemId",id.toString(),"unlimited",true));
    }

    public int claimLateTickets(Scope s, Set<UUID> tickets) {
        if (tickets.isEmpty()) return 0;
        return sql.update("""
            update department_ticket set late_counted_at=now() where tenant_id=? and venue_id=?
            and status='NEW' and late_counted_at is null and id=any(?::uuid[])
            """,s.tenantId(),s.venueId(),tickets.toArray(UUID[]::new));
    }

    public Optional<String> cutoffRule(Scope s) {
        return sql.queryForList("select order_cutoff_rule from location_setting where tenant_id=? and location_id=?",
                String.class,s.tenantId(),s.venueId()).stream().findFirst();
    }
}
