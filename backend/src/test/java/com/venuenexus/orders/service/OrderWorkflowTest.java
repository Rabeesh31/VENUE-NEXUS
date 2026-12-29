package com.venuenexus.orders.service;

import com.venuenexus.orders.controller.OrderController;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import static com.venuenexus.orders.service.Orders.*;
import static com.venuenexus.orders.service.Orders.Status.*;
import static java.util.UUID.randomUUID;
import static org.junit.jupiter.api.Assertions.*;

class OrderWorkflowTest {
    final Scope scope = new Scope(randomUUID(), randomUUID());
    final UUID id = randomUUID(), session = randomUUID(), dish = randomUUID();
    final Instant now = Instant.parse("2026-12-16T08:00:00Z");
    final Caller staff = new Caller(scope, Actor.STAFF, randomUUID(), false,
            EnumSet.allOf(Permission.class), true, Set.of());
    final Caller kitchen = new Caller(scope, Actor.STAFF, randomUUID(), false,
            Set.of(Permission.TICKET_WORK), false, Set.of("KITCHEN"));
    final Caller customer = new Caller(scope, Actor.CUSTOMER, session, false, Set.of(), false, Set.of());
    final List<Item> items = List.of(new Item(randomUUID(), dish, "KITCHEN", "Dosa", 2, "plain"),
            new Item(randomUUID(), dish, "KITCHEN", "Dosa", 1, null),
            new Item(randomUUID(), randomUUID(), "BAR", "Juice", 1, null));
    final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    final Memory store = new Memory();
    final OrderWorkflowService service = at(now);

    OrderWorkflowService at(Instant time) {
        return new OrderWorkflowService(store, Clock.fixed(time, ZoneOffset.UTC), Duration.ofMinutes(15),
                true, new OrderMetrics(registry), (tenant, sid, active) -> {});
    }

    class Memory implements OrderStore {
        volatile Order order = new Order(scope, session, id, "A-42", "Table 1", 0, PLACED, 40000,
                "INR", items, List.of(), List.of(), new Payment(PaymentStatus.UNPAID, null),
                false, false, now, now, null);
        final List<Event> events = new ArrayList<>();
        final List<Audit> audits = new ArrayList<>();
        Map<UUID, Integer> counts = Map.of(dish, 3), reserved = Map.of();
        CyclicBarrier reads;
        Set<String> assigned = Set.of();
        Set<UUID> claimed = ConcurrentHashMap.newKeySet();
        Optional<String> cutoff = Optional.empty();

        public Optional<UUID> sessionForOrder(Scope s, UUID key) {
            return scope.equals(s) && id.equals(key) ? Optional.of(session) : Optional.empty();
        }
        public Optional<Order> find(Scope s, UUID key) {
            Order snapshot = order;
            if (reads != null) {
                try { reads.await(5, TimeUnit.SECONDS); }
                catch (Exception ex) { throw new AssertionError(ex); }
            }
            return Optional.of(snapshot).filter(o -> id.equals(key));
        }
        public Optional<Order> byTicket(Scope s, UUID key) { return Optional.of(order); }
        public List<Order> list(Scope s, UUID sessionId, Status status) { return List.of(order); }

        public synchronized void commit(Caller c, long version, Order result, List<Audit> audit,
                                        List<Event> outbox, StockAction action) {
            if (order.version() != version) throw Failure.conflict();
            if (action == StockAction.RESERVE) {
                var reservation = StockLedger.reserve(counts, result.items());
                counts = reservation.remaining();
                reserved = reservation.reserved();
            } else if (action == StockAction.RESTORE) {
                counts = StockLedger.restore(counts, reserved);
                reserved = Map.of();
            }
            events.addAll(outbox);
            audits.addAll(audit);
            order = result;
        }

        public Set<String> departments(Scope s, UUID user) { return assigned; }
        public void assign(Caller c, UUID user, Set<String> values) { assigned = values; }
        public List<Stock> stock(Scope s) {
            return counts.entrySet().stream().map(e -> new Stock(e.getKey(), e.getValue())).toList();
        }
        public void setStock(Caller c, Stock value) {
            counts = new HashMap<>(counts);
            counts.put(value.menuItemId(), value.quantity());
        }
        public void removeStockLimit(Caller c, UUID itemId) {
            counts = new HashMap<>(counts);
            counts.remove(itemId);
        }
        public int claimLateTickets(Scope s, Set<UUID> ids) {
            return (int) ids.stream().filter(claimed::add).count();
        }
        public Optional<String> cutoffRule(Scope s) { return cutoff; }

        void payment(PaymentStatus state, boolean closed) {
            order = new Order(scope, session, id, order.orderNumber(), order.resource(), order.version(),
                    order.status(), order.totalPaise(), "INR", items, order.tickets(), order.history(),
                    new Payment(state, null), closed, state == PaymentStatus.PROCESSING, now, now, null);
        }
    }

    void fails(String code, Runnable action) {
        assertEquals(code, assertThrows(Failure.class, action::run).code);
    }

    long events(String type) {
        return store.events.stream().filter(e -> e.type().equals(type)).count();
    }

    @Test void stockOffSkipsReservationsAndDisablesManagement() {
        var disabled = new OrderWorkflowService(store, Clock.systemUTC(), Duration.ofMinutes(15),
                false, new OrderMetrics(registry), (tenant, sid, active) -> {});
        store.counts = Map.of(dish, 0);
        disabled.accept(staff, id);
        disabled.cancel(staff, id, "Table issue");
        assertEquals(0, store.counts.get(dish));
        fails("NOT_FOUND", () -> disabled.stock(staff, scope.venueId()));
        fails("NOT_FOUND", () -> disabled.setStock(staff, dish, 1));
        fails("NOT_FOUND", () -> disabled.removeStockLimit(staff, dish));
        fails("FORBIDDEN", () -> disabled.stock(kitchen, scope.venueId()));
    }

    @Test void deletingLimitDuringReservationDoesNotRecreateItOnCancel() {
        service.accept(staff, id);
        service.removeStockLimit(staff, dish);
        service.cancel(staff, id, "Kitchen closing");
        assertTrue(store.counts.isEmpty());
    }

    @Test void stockHttpRequiresAnExplicitChoice() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new OrderController(service, () -> staff)).build();
        var path = "/api/v1/staff/stock/{id}";
        for (String body : List.of("{}", "{\"quantity\":-1}", "{\"quantity\":0,\"unlimited\":true}")) {
            mvc.perform(put(path, dish).contentType("application/json").content(body))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
        assertEquals(3, store.counts.get(dish));
        mvc.perform(put(path, dish).contentType("application/json").content("{\"quantity\":0}"))
                .andExpect(status().isOk());
        assertFalse(service.stock(staff, scope.venueId()).getFirst().available());
        mvc.perform(put(path, dish).contentType("application/json").content("{\"quantity\":null}"))
                .andExpect(status().isOk());
        assertTrue(store.counts.isEmpty());
        mvc.perform(put(path, dish).contentType("application/json").content("{\"unlimited\":true}"))
                .andExpect(status().isOk());
        service.accept(staff, id);
        assertTrue(store.reserved.isEmpty());
    }

    @Test void staffHistoryIncludesStaffIdAndAmounts() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new OrderController(service, () -> staff)).build();
        mvc.perform(post("/api/v1/staff/orders/{id}/accept", id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalPaise").value(40000))
                .andExpect(jsonPath("$.currency").value("INR"))
                .andExpect(jsonPath("$.updatedAt").exists())
                .andExpect(jsonPath("$.history[0].actorId").value(staff.id().toString()));
        service.advance(kitchen, store.order.tickets().getFirst().ticketId(), Stage.PREPARING);
        assertNull(store.order.history().getLast().actorId());
    }

    @Test void customerSessionIdNeverAppearsInStaffHistory() {
        service.cancel(customer, id, null);
        assertEquals(session, store.order.history().getFirst().actorId());
        assertNull(new OrderController(service, () -> staff).order(id).history().getFirst().actorId());
    }

    @Test void departmentUpdatesValidateCodesAndAllowClearing() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new OrderController(service, () -> staff)).build();
        var path = "/api/v1/staff/users/{id}/departments";
        mvc.perform(put(path, kitchen.id()).contentType("application/json")
                .content("{\"departments\":[\"KITCHEN\"]}")).andExpect(status().isOk());
        mvc.perform(get(path, kitchen.id())).andExpect(jsonPath("$.departments[0]").value("KITCHEN"));
        for (String code : List.of("", " BAR", "BAR\n", "x".repeat(41))) {
            fails("VALIDATION_FAILED", () -> service.assign(staff, kitchen.id(), Set.of(code)));
        }
        assertEquals(Set.of("KITCHEN"), store.assigned);
        service.assign(staff, kitchen.id(), Set.of());
        assertTrue(store.assigned.isEmpty());
    }

    @Test void lateFirstEvenWhenOlderTicketWasRecentlyResetAndPollsRepeat() {
        var tickets = service.accept(staff, id).tickets();
        var resetId = tickets.getFirst().ticketId();
        service.advance(staff, resetId, Stage.PREPARING);
        var later = at(now.plusSeconds(1000));
        later.reset(staff, resetId, "Recheck");
        var cards = later.queue(staff).tickets().get(Stage.NEW);
        assertEquals(tickets.getLast().ticketId(), cards.getFirst().ticketId());
        assertTrue(cards.getFirst().late());
        assertFalse(cards.getLast().late());
        later.queue(staff);
        assertEquals(1, registry.get("ticket_late_total").counter().count());
        at(now.plusSeconds(2000)).queue(kitchen);
        assertEquals(2, registry.get("ticket_late_total").counter().count());
    }

    @Test void configuredThresholdAndCutoffOverrideDefaults() {
        var configured = new OrderWorkflowService(store, Clock.fixed(now.plusSeconds(61), ZoneOffset.UTC),
                Duration.ofMinutes(1), true, new OrderMetrics(registry), (tenant, sid, active) -> {});
        service.accept(staff, id);
        assertTrue(configured.queue(kitchen).tickets().get(Stage.NEW).getFirst().late());
        store.cutoff = Optional.of("CUSTOM_RULE");
        assertEquals("CUSTOM_RULE", service.cutoffRule(scope));
        assertThrows(IllegalArgumentException.class,
                () -> new OrderWorkflowService(store, Clock.systemUTC(), Duration.ZERO, false,
                        new OrderMetrics(registry), (tenant, sid, active) -> {}));
    }

    @Test void acceptMetricExcludesFailedOrDuplicateWrites() {
        service.setStock(staff, dish, 0);
        fails("OUT_OF_STOCK", () -> service.accept(staff, id));
        service.setStock(staff, dish, 3);
        service.accept(staff, id);
        fails("INVALID_ORDER_TRANSITION", () -> service.accept(staff, id));
        assertEquals(1, registry.get("order_accepted_total").counter().count());
    }

    @Test void rejectionMetricWaitsForCommit() {
        org.springframework.transaction.support.TransactionSynchronizationManager.initSynchronization();
        try {
            service.reject(staff, id, "Kitchen closed");
            var counter = registry.get("order_rejected_total").counter();
            assertEquals(0, counter.count());
            org.springframework.transaction.support.TransactionSynchronizationManager
                    .getSynchronizations().forEach(sync -> sync.afterCommit());
            assertEquals(1, counter.count());
        } finally {
            org.springframework.transaction.support.TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test void latePaymentAfterServingCompletesExactlyOnce() {
        ready();
        service.served(staff, id);
        store.payment(PaymentStatus.PAID, false);
        service.completeIfEligible(scope, id);
        service.completeIfEligible(scope, id);
        assertEquals(COMPLETED, store.order.status());
        assertEquals(5, store.order.history().size());
    }

    @Test void unpaidClosedSessionRemainsVisibleToStaff() {
        ready();
        service.served(staff, id);
        store.payment(PaymentStatus.UNPAID, true);
        service.completeIfEligible(scope, id);
        var result = service.list(staff, COMPLETED).getFirst();
        assertEquals(PaymentStatus.UNPAID, result.payment().status());
        assertTrue(result.billable());
    }

    @Test void unauthorizedAndCrossVenueRequestsCannotMutateTickets() throws Exception {
        var ticket = service.accept(staff, id).tickets().getFirst().ticketId();
        var other = new Caller(new Scope(scope.tenantId(), randomUUID()), Actor.STAFF,
                staff.id(), false, staff.permissions(), true, Set.of());
        fails("NOT_FOUND", () -> service.advance(other, ticket, Stage.PREPARING));
        fails("VALIDATION_FAILED", () -> service.advance(staff, ticket, null));
        var mvc = MockMvcBuilders.standaloneSetup(new OrderController(service, () -> kitchen)).build();
        mvc.perform(post("/api/v1/staff/tickets/{id}/reset", ticket).contentType("application/json")
                .content("{\"reason\":\"Mistake\"}")).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/staff/orders")).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/staff/users/{id}/departments", kitchen.id())).andExpect(status().isForbidden());
        assertEquals(ACCEPTED, store.order.status());
    }

    @Test void disallowServingEarlyAndRejectionAfterAcceptance() {
        fails("INVALID_ORDER_TRANSITION", () -> service.served(staff, id));
        service.accept(staff, id);
        fails("INVALID_ORDER_TRANSITION", () -> service.reject(staff, id, "Kitchen closed"));
        fails("INVALID_ORDER_TRANSITION", () -> service.served(staff, id));
        assertEquals(1, store.order.history().size());
    }

    @Test void acceptSplitsByDepartmentAndRejectsReplay() {
        var result = service.accept(staff, id);
        assertEquals(ACCEPTED, result.status());
        assertEquals(2, result.tickets().size());
        assertEquals(2, result.tickets().getFirst().items().size());
        fails("INVALID_ORDER_TRANSITION", () -> service.accept(staff, id));
        assertEquals(2, events("ticket.created"));
        assertEquals(1, events("order.accepted"));
        assertEquals(1, events("order.status_changed"));
        assertEquals("ORDER_ACCEPTED", store.audits.getFirst().type());
    }

    @Test void httpAcceptanceAndConflictUseThePublishedRoutes() throws Exception {
        var api = MockMvcBuilders.standaloneSetup(new OrderController(service, () -> staff)).build();
        String path = "/api/v1/staff/orders/{id}/accept";
        api.perform(post(path, id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.tickets.length()").value(2));
        api.perform(post(path, id)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_ORDER_TRANSITION"));
    }

    @Test void httpTrackingOmitsInternalDataAndSupportsCancellation() throws Exception {
        var api = MockMvcBuilders.standaloneSetup(new OrderController(service, () -> customer)).build();
        api.perform(get("/api/v1/customer/orders")).andExpect(status().isOk())
                .andExpect(jsonPath("$.orders[0].paymentStatus").value("UNPAID"))
                .andExpect(jsonPath("$.orders[0].history").doesNotExist())
                .andExpect(jsonPath("$.orders[0].sessionId").doesNotExist());
        api.perform(post("/api/v1/customer/orders/{id}/cancel", id))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test void acceptedOrderCancellationRestoresExactReservationOnlyOnce() {
        service.accept(staff, id);
        service.setStock(staff, dish, 5);
        service.cancel(staff, id, "Table issue");
        assertEquals(8, store.counts.get(dish));
        fails("INVALID_ORDER_TRANSITION", () -> service.cancel(staff, id, "Table issue"));
        assertEquals(8, store.counts.get(dish));
    }

    @Test void twoStaffReadTheSameVersion() throws Exception {
        store.reads = new CyclicBarrier(2);
        Callable<String> attempt = () -> {
            try { return service.accept(staff, id).status().name(); }
            catch (Failure f) { return f.code; }
        };
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(attempt);
            var b = pool.submit(attempt);
            assertEquals(Set.of("ACCEPTED", "INVALID_ORDER_TRANSITION"), Set.of(a.get(), b.get()));
        }
        assertEquals(1, events("order.accepted"));
    }

    @Test void rejectionRequiresReasonAndExcludesFromBilling() {
        fails("VALIDATION_FAILED", () -> service.reject(staff, id, "  "));
        fails("VALIDATION_FAILED", () -> service.reject(staff, id, "x".repeat(201)));
        assertFalse(service.reject(staff, id, "Kitchen closed").billable());
        var api = new OrderController(service, () -> customer);
        assertEquals("Kitchen closed", api.tracking(id).rejectedReason());
        assertEquals(1, events("order.rejected"));
    }

    @Test void customerMayCancelOnlyPlaced() {
        var result = service.cancel(customer, id, null);
        assertEquals(CANCELLED, result.status());
        assertFalse(result.billable());
        assertEquals(Actor.CUSTOMER, result.history().getFirst().actorType());
        fails("INVALID_ORDER_TRANSITION", () -> service.cancel(customer, id, null));
    }

    @Test void cancellationRestoresTrackedStockAndExpiresQueueNotice() {
        var accepted = service.accept(staff, id);
        assertFalse(service.stock(staff, scope.venueId()).getFirst().available());
        fails("INVALID_ORDER_TRANSITION", () -> service.cancel(customer, id, null));
        fails("VALIDATION_FAILED", () -> service.cancel(staff, id, ""));
        service.advance(kitchen, accepted.tickets().getFirst().ticketId(), Stage.PREPARING);
        var result = service.cancel(staff, id, "Table issue");
        assertEquals("Table issue", result.reason(CANCELLED));
        assertEquals(3, store.counts.get(dish));
        assertEquals(2, events("ticket.cancelled"));
        assertTrue(result.tickets().stream().allMatch(t -> t.status() == Stage.CANCELLED));
        assertEquals(1, service.queue(kitchen).recentlyCancelled().size());
        assertTrue(at(now.plusSeconds(601)).queue(staff).recentlyCancelled().isEmpty());
    }

    @Test void insufficientStockLeavesEverythingUnchanged() {
        service.setStock(staff, dish, 2);
        fails("OUT_OF_STOCK", () -> service.accept(staff, id));
        assertEquals(PLACED, store.order.status());
        assertEquals(2, store.counts.get(dish));
        assertTrue(store.events.isEmpty());
        assertTrue(store.audits.isEmpty());
    }

    @Test void paidAndProcessingOrdersCannotBeCancelled() {
        store.payment(PaymentStatus.PAID, false);
        fails("INVALID_ORDER_TRANSITION", () -> service.cancel(staff, id, "Table issue"));
        store.payment(PaymentStatus.PROCESSING, false);
        fails("PAYMENT_IN_FLIGHT", () -> service.cancel(customer, id, null));
        fails("PAYMENT_IN_FLIGHT", () -> service.cancel(staff, id, "Table issue"));
    }

    @Test void assignedQueueAndLateThreshold() {
        var tickets = service.accept(staff, id).tickets();
        assertEquals(2, service.queue(staff).tickets().get(Stage.NEW).size());
        var queue = at(now.plusSeconds(901)).queue(kitchen).tickets().get(Stage.NEW);
        assertEquals(1, queue.size());
        assertTrue(queue.getFirst().late());
        assertFalse(at(now.plusSeconds(900)).queue(kitchen).tickets().get(Stage.NEW).getFirst().late());
        fails("FORBIDDEN", () -> service.advance(kitchen, tickets.getLast().ticketId(), Stage.PREPARING));
        fails("INVALID_ORDER_TRANSITION", () -> service.advance(staff, tickets.getFirst().ticketId(), Stage.READY));
    }

    void ready() {
        var tickets = service.accept(staff, id).tickets();
        for (var ticket : tickets) {
            service.advance(staff, ticket.ticketId(), Stage.PREPARING);
            assertEquals(PREPARING, store.order.status());
            service.advance(staff, ticket.ticketId(), Stage.READY);
        }
        assertEquals(2, events("ticket.ready"));
        assertEquals(READY, store.order.status());
    }

    @Test void sessionClosureCompletesServedOrderOnce() {
        ready();
        fails("INVALID_ORDER_TRANSITION", () -> service.cancel(staff, id, "Too late"));
        assertEquals(SERVED, service.served(staff, id).status());
        service.completeIfEligible(scope, id);
        assertEquals(SERVED, store.order.status());
        store.payment(PaymentStatus.UNPAID, true);
        service.completeIfEligible(scope, id);
        service.completeIfEligible(scope, id);
        assertEquals(COMPLETED, store.order.status());
        assertEquals(5, events("order.status_changed"));
    }

    @Test void alreadyPaidCompletesImmediatelyOnServe() {
        ready();
        store.payment(PaymentStatus.PAID, false);
        assertEquals(COMPLETED, service.served(staff, id).status());
        fails("INVALID_ORDER_TRANSITION", () -> service.reset(staff,
                store.order.tickets().getFirst().ticketId(), "Too late"));
    }

    @Test void auditedResetReopensOrderOneStepAtATime() {
        ready();
        UUID ticket = store.order.tickets().getFirst().ticketId();
        fails("FORBIDDEN", () -> service.reset(kitchen, ticket, "Mistake"));
        fails("VALIDATION_FAILED", () -> service.reset(staff, ticket, null));
        assertEquals(Stage.PREPARING, service.reset(staff, ticket, "Mistake").status());
        assertEquals(PREPARING, store.order.status());
        assertEquals(Stage.NEW, service.reset(staff, ticket, "Mistake").status());
        assertEquals("RECOVERY_ACTION", store.audits.getLast().type());
        fails("INVALID_ORDER_TRANSITION", () -> service.reset(staff, ticket, "Mistake"));
    }

    @Test void tenantSessionAndReadOnlyBoundaries() {
        var stranger = new Caller(scope, Actor.CUSTOMER, randomUUID(), false, Set.of(), false, Set.of());
        var other = new Caller(new Scope(randomUUID(), scope.venueId()), Actor.STAFF, staff.id(),
                false, staff.permissions(), true, Set.of());
        var view = new Caller(scope, Actor.CUSTOMER, session, true, Set.of(), false, Set.of());
        assertTrue(service.list(stranger, null).isEmpty());
        fails("NOT_FOUND", () -> service.get(stranger, id));
        fails("NOT_FOUND", () -> service.accept(other, id));
        assertTrue(service.queue(other).tickets().get(Stage.NEW).isEmpty());
        assertEquals(id, service.get(view, id).orderId());
        fails("FORBIDDEN", () -> service.cancel(view, id, null));
        fails("FORBIDDEN", () -> service.assign(kitchen, staff.id(), Set.of()));
        fails("FORBIDDEN", () -> service.stock(staff, randomUUID()));
        fails("FORBIDDEN", () -> new OrderController(service, () -> customer).accept(id));
        assertEquals("UNTIL_ACCEPTED", service.cutoffRule(scope));
    }
}
