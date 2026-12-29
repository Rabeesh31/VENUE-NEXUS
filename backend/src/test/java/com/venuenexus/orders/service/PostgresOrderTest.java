package com.venuenexus.orders.service;

import com.venuenexus.audit.adapter.JdbcAuditLogStore;
import com.venuenexus.audit.service.AuditDetailsSanitizer;
import com.venuenexus.audit.service.AuditLogService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.*;
import java.util.*;
import java.util.concurrent.*;

import static com.venuenexus.orders.service.Orders.*;
import static java.util.UUID.randomUUID;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="VN_ORDER_TEST_URL", matches="jdbc:postgresql://127[.]0[.]0[.]1:[0-9]+/phase4_test")
class PostgresOrderTest {
    static JdbcTemplate sql;
    static TransactionTemplate tx;
    final UUID tenant=randomUUID(), venue=randomUUID(), user=randomUUID(), session=randomUUID(),
            order=randomUUID(), menu=randomUUID();
    final Scope scope = new Scope(tenant,venue);
    final Caller staff = new Caller(scope,Actor.STAFF,user,false,EnumSet.allOf(Permission.class),true,Set.of());
    final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    JdbcOrderStore store;
    OrderWorkflowService service;

    @BeforeAll static void migrate() {
        var ds = new DriverManagerDataSource(System.getenv("VN_ORDER_TEST_URL"),
                System.getenv("PGUSER"),System.getenv("PGPASSWORD"));
        sql = new JdbcTemplate(ds);
        tx = new TransactionTemplate(new DataSourceTransactionManager(ds));
        Flyway.configure().dataSource(ds).load().migrate();
    }

    OrderWorkflowService workflow(Clock clock) {
        return new OrderWorkflowService(store,clock,Duration.ofMinutes(15),true,new OrderMetrics(registry),
                (t,s,active) -> sql.queryForObject(
                        "select id from customer_session where tenant_id=? and id=? for update",UUID.class,t,s));
    }

    @BeforeEach void seed() {
        store = new JdbcOrderStore(sql,new AuditLogService(new JdbcAuditLogStore(sql),new AuditDetailsSanitizer()),
                (tenantId, sessionId) -> sql.update("""
                    update payment set status='CANCELLED', version=version+1
                    where tenant_id=? and session_id=? and status='CREATED'
                    """,tenantId,sessionId));
        service = workflow(Clock.systemUTC());
        UUID org=randomUUID(), resource=randomUUID();
        tx.executeWithoutResult(v -> {
            sql.update("insert into tenant(id,name) values(?,?)",tenant,tenant.toString());
            sql.update("insert into organisation(id,tenant_id,name) values(?,?,'Demo')",org,tenant);
            sql.update("insert into location(id,tenant_id,organisation_id,name) values(?,?,?,'Demo')",venue,tenant,org);
            sql.update("""
                insert into app_user(id,tenant_id,organisation_id,location_id,email,password_hash,display_name,role)
                values(?,?,?,?,?,'test','Operator','STAFF')
                """,user,tenant,org,venue,user+"@example.invalid");
            sql.update("""
                insert into resource(id,tenant_id,location_id,resource_code,display_name,resource_type)
                values(?,?,?,'T1','Table 1','TABLE')
                """,resource,tenant,venue);
            sql.update("""
                insert into customer_session(id,tenant_id,venue_id,resource_id,mobile_hash,state,expires_at)
                values(?,?,?,?,'test','ACTIVE',now()+interval '1 hour')
                """,session,tenant,venue,resource);
            sql.update("""
                insert into menu_item(id,tenant_id,venue_id,name,price_paise,category,department)
                values(?,?,?,'Dosa',100,'Food','KITCHEN')
                """,menu,tenant,venue);
            sql.update("""
                insert into customer_order(id,tenant_id,venue_id,session_id,order_number,total_paise,idempotency_key)
                values(?,?,?,?,'A-1',200,'one')
                """,order,tenant,venue,session);
            sql.update("""
                insert into order_item(tenant_id,order_id,menu_item_id,name_snapshot,unit_price_paise,quantity,line_total_paise)
                values(?,?,?,'Dosa',100,2,200)
                """,tenant,order,menu);
            service.setStock(staff,menu,2);
        });
    }

    private UUID payment(String status, int amount) {
        UUID id=randomUUID();
        sql.update("""
            insert into payment(id,tenant_id,venue_id,session_id,provider,amount_paise,status,idempotency_key)
            values(?,?,?,?,'FAKE',?,?,?)
            """,id,tenant,venue,session,amount,status,id.toString());
        return id;
    }

    private String paymentStatus(UUID id) {
        return sql.queryForObject("select status from payment where tenant_id=? and id=?",String.class,tenant,id);
    }

    @Test void failedOutboxInsertRollsBackInvalidationAndCancellation() {
        UUID checkout = payment("CREATED",200);
        tx.executeWithoutResult(v -> service.accept(staff,order));
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class, () -> tx.executeWithoutResult(v -> {
            // Transactional DDL rolls back with the failed write on this disposable database.
            sql.execute("alter table outbox_event add constraint test_outbox_failure check (event_type <> 'order.cancelled') not valid");
            service.cancel(staff,order,"Table issue");
        }));
        assertEquals("CREATED",paymentStatus(checkout));
        assertEquals(Status.ACCEPTED,service.get(staff,order).status());
        assertEquals(0,service.stock(staff,venue).getFirst().quantity());
        assertEquals(0,sql.queryForObject("select count(*) from audit_log where tenant_id=? and event_type='ORDER_CANCELLED'",
                Integer.class,tenant));
        tx.executeWithoutResult(v -> service.cancel(staff,order,"Table issue"));
        assertEquals("CANCELLED",paymentStatus(checkout));
        assertEquals(2,service.stock(staff,venue).getFirst().quantity());
    }

    @Test void sessionProcessingBlocksUnlinkedOrdersAndCutoffsRespectLocation() {
        tx.executeWithoutResult(v -> {
            sql.update("insert into location_setting(tenant_id,location_id) values(?,?)",tenant,venue);
            assertTrue(service.get(staff,order).withinCutoff(service.cutoffRule(scope)));
            var ticket = service.accept(staff,order).tickets().getFirst();
            assertFalse(service.get(staff,order).withinCutoff(service.cutoffRule(scope)));
            sql.update("update location_setting set order_cutoff_rule='UNTIL_PREPARING' where tenant_id=?",tenant);
            assertTrue(service.get(staff,order).withinCutoff(service.cutoffRule(scope)));
            service.advance(staff,ticket.ticketId(),Stage.PREPARING);
            assertFalse(service.get(staff,order).withinCutoff(service.cutoffRule(scope)));
            sql.update("update location_setting set order_cutoff_rule='NONE' where tenant_id=?",tenant);
            assertTrue(service.get(staff,order).withinCutoff(service.cutoffRule(scope)));
            UUID checkout = payment("PROCESSING",200);
            var customer = new Caller(scope,Actor.CUSTOMER,session,false,Set.of(),false,Set.of());
            var tracking = new com.venuenexus.orders.controller.OrderController(service,()->customer).tracking(order);
            assertTrue(tracking.paymentInFlight());
            assertFalse(tracking.withinCutoff());
            assertEquals(PaymentStatus.UNPAID,tracking.paymentStatus());
            assertEquals("PAYMENT_IN_FLIGHT",assertThrows(Failure.class,
                    () -> service.cancel(staff,order,"Table issue")).code);
            assertEquals("PROCESSING",paymentStatus(checkout));
        });
    }

    @Test void partialAllocationCannotCompleteOrPermitCancellation() {
        tx.executeWithoutResult(v -> {
            var ticket = service.accept(staff,order).tickets().getFirst();
            UUID partial = payment("PAID",50);
            sql.update("insert into payment_order_link(payment_id,order_id,tenant_id,amount_paise) values(?,?,?,50)",
                    partial,order,tenant);
            assertEquals("INVALID_ORDER_TRANSITION",assertThrows(Failure.class,
                    () -> service.cancel(staff,order,"Table issue")).code);
            service.advance(staff,ticket.ticketId(),Stage.PREPARING);
            service.advance(staff,ticket.ticketId(),Stage.READY);
            assertEquals(Status.SERVED,service.served(staff,order).status());
            assertEquals(150,new SessionBillService(sql).outstanding(tenant,session));
            UUID rest = payment("PAID",150);
            sql.update("insert into payment_order_link(payment_id,order_id,tenant_id,amount_paise) values(?,?,?,150)",
                    rest,order,tenant);
            service.completeIfEligible(scope,order);
            assertEquals(Status.COMPLETED,service.get(staff,order).status());
        });
    }

    @Test void mixedStockMultipleDepartmentsRecoveryAndPolling() {
        tx.executeWithoutResult(v -> {
            UUID drink=randomUUID();
            sql.update("""
                insert into menu_item(id,tenant_id,venue_id,name,price_paise,category,department)
                values(?,?,?,'Tea',50,'Drink','BAR')
                """,drink,tenant,venue);
            sql.update("""
                insert into order_item(tenant_id,order_id,menu_item_id,name_snapshot,unit_price_paise,quantity,line_total_paise)
                values(?,?,?,'Tea',50,1,50)
                """,tenant,order,drink);
            sql.update("update customer_order set total_paise=250 where id=?",order);
            var tickets=service.accept(staff,order).tickets();
            assertEquals(2,tickets.size());
            assertEquals(1,service.stock(staff,venue).size());
            var kitchen=new Caller(scope,Actor.STAFF,user,false,Set.of(Permission.TICKET_WORK),false,Set.of("KITCHEN"));
            var later=workflow(Clock.offset(Clock.systemUTC(),Duration.ofMinutes(16)));
            assertEquals(1,later.queue(kitchen).tickets().get(Stage.NEW).size());
            assertEquals(2,later.queue(staff).tickets().get(Stage.NEW).size());
            assertEquals(2,sql.queryForObject("select count(*) from department_ticket where tenant_id=? and late_counted_at is not null",Integer.class,tenant));
            for (var ticket:tickets) {
                service.advance(staff,ticket.ticketId(),Stage.PREPARING);
                service.advance(staff,ticket.ticketId(),Stage.READY);
            }
            assertEquals(Status.READY,service.get(staff,order).status());
            service.reset(staff,tickets.getFirst().ticketId(),"Recheck");
            service.cancel(staff,order,"Table issue");
            assertEquals(2,service.queue(staff).recentlyCancelled().size());
            assertTrue(later.queue(staff).recentlyCancelled().isEmpty());
            assertEquals(List.of(new Stock(menu,2)),service.stock(staff,venue));
        });
    }

    @Test void checkoutAndCancellationSerializeOnTheSession() throws Exception {
        UUID checkout=payment("CREATED",200);
        var locked=new CountDownLatch(1);
        var started=new CountDownLatch(1);
        try (var pool=Executors.newFixedThreadPool(2)) {
            var pay=pool.submit(() -> tx.executeWithoutResult(v -> {
                sql.queryForObject("select id from customer_session where tenant_id=? and id=? for update",
                        UUID.class,tenant,session);
                locked.countDown();
                try { assertTrue(started.await(5,TimeUnit.SECONDS)); }
                catch (InterruptedException e) { throw new AssertionError(e); }
                sql.update("update payment set status='PROCESSING' where tenant_id=? and id=?",tenant,checkout);
            }));
            assertTrue(locked.await(5,TimeUnit.SECONDS));
            var cancel=pool.submit(() -> {
                started.countDown();
                return assertThrows(Failure.class, () -> tx.executeWithoutResult(v ->
                        service.cancel(staff,order,"Table issue"))).code;
            });
            pay.get(10,TimeUnit.SECONDS);
            assertEquals("PAYMENT_IN_FLIGHT",cancel.get(10,TimeUnit.SECONDS));
        }
        assertEquals(Status.PLACED,service.get(staff,order).status());
        assertEquals("PROCESSING",paymentStatus(checkout));
    }

    @Test void queueIgnoresHistoricalOrders() {
        tx.executeWithoutResult(v -> {
            sql.update("""
                insert into customer_order(tenant_id,venue_id,session_id,status,total_paise,idempotency_key)
                select ?,?,?,'COMPLETED',200,'historical-'||n from generate_series(1,1000) n
                """,tenant,venue,session);
            service.accept(staff,order);
            long start=System.nanoTime();
            assertEquals(1,service.queue(staff).tickets().get(Stage.NEW).size());
            long millis=TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start);
            org.slf4j.LoggerFactory.getLogger(PostgresOrderTest.class)
                    .info("Queue with one active and 1000 historical orders took {} ms",millis);
            assertTrue(millis<5000,"Local queue query exceeded the five-second polling interval");
            v.setRollbackOnly();
        });
    }

    @Test void competingOrdersCannotOversell() throws Exception {
        UUID other=randomUUID();
        sql.update("""
            insert into customer_order(id,tenant_id,venue_id,session_id,order_number,total_paise,idempotency_key)
            values(?,?,?,?,'A-2',200,'two')
            """,other,tenant,venue,session);
        sql.update("""
            insert into order_item(tenant_id,order_id,menu_item_id,name_snapshot,unit_price_paise,quantity,line_total_paise)
            values(?,?,?,'Dosa',100,2,200)
            """,tenant,other,menu);
        var barrier=new CyclicBarrier(2);
        try (var pool=Executors.newFixedThreadPool(2)) {
            var attempts = new ArrayList<Future<String>>();
            for (UUID id : List.of(order,other)) {
                attempts.add(pool.submit(() -> {
                    barrier.await(5,TimeUnit.SECONDS);
                    try { return tx.execute(v -> service.accept(staff,id).status().name()); }
                    catch (Failure e) { return e.code; }
                }));
            }
            assertEquals(Set.of("ACCEPTED","OUT_OF_STOCK"),Set.of(attempts.getFirst().get(),attempts.getLast().get()));
        }
        assertEquals(0,service.stock(staff,venue).getFirst().quantity());
        assertEquals(1,service.list(staff,Status.PLACED).size());
    }

    @Test void orderPlacementAndBill() {
        tx.executeWithoutResult(v -> {
            var guard = org.mockito.Mockito.mock(com.venuenexus.session.service.PaymentInFlightGuard.class);
            var placement = new OrderPlacementService(sql,store,guard);
            var bill = new SessionBillService(sql);
            var customer = new Caller(scope,Actor.CUSTOMER,session,false,Set.of(),false,Set.of());
            UUID cart=randomUUID();
            sql.update("insert into server_side_cart(id,tenant_id,venue_id,session_id) values(?,?,?,?)",
                    cart,tenant,venue,session);
            sql.update("""
                insert into cart_item(tenant_id,cart_id,menu_item_id,quantity,unit_price_paise,line_total_paise)
                values(?,?,?,2,1,2)
                """,tenant,cart,menu);
            String key = randomUUID().toString();
            var lines = List.of(new OrderPlacementService.Line(menu,2,null));
            assertThrows(Failure.class,()->placement.place(customer,key,List.of(new OrderPlacementService.Line(menu,1,null))));
            UUID obsolete = payment("CREATED",200);
            var placed = placement.place(customer,key,lines);
            assertEquals("CANCELLED",paymentStatus(obsolete));
            UUID replacement = payment("CREATED",400);
            assertEquals(200,placed.totalPaise());
            assertEquals(placed,placement.place(customer,key,lines));
            assertEquals("CREATED",paymentStatus(replacement));
            org.mockito.Mockito.verify(guard,org.mockito.Mockito.atLeastOnce()).guardNewOrder(tenant,session);
            assertEquals(400,bill.outstanding(tenant,session));
            assertEquals(0,bill.outstanding(randomUUID(),session));
            service.reject(staff,order,"Table issue");
            assertEquals(200,bill.outstanding(tenant,session));
            service.cancel(customer,placed.orderId(),null);
            assertEquals("CANCELLED",paymentStatus(replacement));
            assertEquals(0,bill.outstanding(tenant,session));
            assertEquals(1,sql.queryForObject("""
                select count(*) from outbox_event where tenant_id=? and event_type='order.placed'
                and payload->'payload'->>'sessionId'=? and payload->'payload'->>'totalPaise'='200'
                """,Integer.class,tenant,session.toString()));
        });
    }

    @Test void stockQueueAndCancel() {
        tx.executeWithoutResult(v -> {
            service.assign(staff,user,Set.of("KITCHEN"));
            assertEquals(Set.of("KITCHEN"),service.departments(staff,user));
            service.accept(staff,order);
            assertEquals(1,sql.queryForObject("""
                select count(*) from outbox_event where tenant_id=? and event_type='ticket.created'
                and aggregate_id=? and payload->'payload'->>'department'='KITCHEN'
                """,Integer.class,tenant,order.toString()));
            assertFalse(sql.queryForObject("select available from menu_item where id=?",Boolean.class,menu));
            var later = workflow(Clock.offset(Clock.systemUTC(),Duration.ofMinutes(16)));
            assertTrue(later.queue(staff).tickets().get(Stage.NEW).getFirst().late());
            later.queue(staff);
            assertTrue(store.find(new Scope(randomUUID(),venue),order).isEmpty());
            assertTrue(store.find(new Scope(tenant,randomUUID()),order).isEmpty());
            service.cancel(staff,order,"Table issue");
            assertEquals(2,service.stock(staff,venue).getFirst().quantity());
            assertEquals("Table issue",store.find(scope,order).orElseThrow().reason(Status.CANCELLED));
            assertEquals(1,service.queue(staff).recentlyCancelled().size());
            assertEquals(1,sql.queryForObject("""
                select count(*) from outbox_event where tenant_id=? and event_type='ticket.cancelled'
                and payload->>'eventId'=id::text and payload->'payload'->>'orderId'=?
                """,Integer.class,tenant,order.toString()));
        });
        assertEquals(1,registry.get("ticket_late_total").counter().count());
    }

    @Test void ticketRecoveryAndPaidCompletion() {
        tx.executeWithoutResult(v -> {
            var ticket=service.accept(staff,order).tickets().getFirst().ticketId();
            service.advance(staff,ticket,Stage.PREPARING);
            service.advance(staff,ticket,Stage.READY);
            service.reset(staff,ticket,"Wrong ticket");
            service.advance(staff,ticket,Stage.READY);
            UUID payment=randomUUID();
            sql.update("""
                insert into payment(id,tenant_id,venue_id,session_id,provider,amount_paise,status,idempotency_key)
                values(?,?,?,?,'FAKE',200,'PAID',?)
                """,payment,tenant,venue,session,payment.toString());
            sql.update("insert into payment_order_link(payment_id,order_id,tenant_id,amount_paise) values(?,?,?,200)",
                    payment,order,tenant);
            assertEquals(0,new SessionBillService(sql).outstanding(tenant,session));
            service.served(staff,order);
            Order saved=service.get(staff,order);
            assertEquals(Status.COMPLETED,saved.status());
            assertEquals(Status.SERVED,saved.history().get(saved.history().size()-2).to());
            assertEquals(1,sql.queryForObject("select count(*) from audit_log where tenant_id=? and event_type='RECOVERY_ACTION'",
                    Integer.class,tenant));
        });
    }

    @Test void rollbackAndConcurrentAcceptance() throws Exception {
        assertThrows(IllegalStateException.class, () -> tx.executeWithoutResult(v -> {
            service.accept(staff,order);
            throw new IllegalStateException("simulate transaction failure");
        }));
        assertEquals(Status.PLACED,service.get(staff,order).status());
        assertEquals(2,service.stock(staff,venue).getFirst().quantity());
        assertEquals(0,sql.queryForObject("select count(*) from outbox_event where tenant_id=?",Integer.class,tenant));
        assertEquals(0,sql.queryForObject("select count(*) from audit_log where tenant_id=? and event_type='ORDER_ACCEPTED'",
                Integer.class,tenant));
        var start = new CyclicBarrier(2);
        Callable<String> attempt = () -> {
            start.await(5,TimeUnit.SECONDS);
            try { return tx.execute(v -> service.accept(staff,order).status().name()); }
            catch (Failure ex) { return ex.code; }
        };
        try (var pool=Executors.newFixedThreadPool(2)) {
            var a=pool.submit(attempt);
            var b=pool.submit(attempt);
            assertEquals(Set.of("ACCEPTED","INVALID_ORDER_TRANSITION"),Set.of(a.get(),b.get()));
        }
        assertEquals(1,service.get(staff,order).tickets().size());
        assertEquals(1,registry.get("order_accepted_total").counter().count());
    }
}
