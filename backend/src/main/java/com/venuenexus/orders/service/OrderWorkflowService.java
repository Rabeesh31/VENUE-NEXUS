package com.venuenexus.orders.service;

import java.time.*;
import java.util.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.access.prepost.PreAuthorize;

import static com.venuenexus.orders.service.Orders.*;
import static com.venuenexus.orders.service.Orders.Status.*;
import static com.venuenexus.orders.service.OrderStore.StockAction;

@Transactional
public class OrderWorkflowService {
    private final OrderStore store;
    private final Clock clock;
    private final Duration lateAfter;

    private final boolean stockEnabled;
    private final OrderMetrics metrics;
    private final CancellationGuard guard;

    @FunctionalInterface
    interface CancellationGuard {
        void check(UUID tenantId, UUID sessionId, boolean requireActive);
    }

    OrderWorkflowService(OrderStore store, Clock clock, Duration lateAfter,
                         boolean stockEnabled, OrderMetrics metrics, CancellationGuard guard) {
        this.guard = Objects.requireNonNull(guard);
        this.stockEnabled = stockEnabled;
        this.metrics = metrics;
        this.store = store;
        this.clock = clock;
        if (!lateAfter.isPositive()) throw new IllegalArgumentException("Invalid ticket threshold");
        this.lateAfter = lateAfter;
    }

    private Order scoped(Caller caller, Optional<Order> result) {
        return result.filter(o -> caller.scope().equals(o.scope()))
                .filter(o -> caller.actor() != Actor.CUSTOMER || caller.id().equals(o.sessionId()))
                .orElseThrow(Failure::missing);
    }

    private static void allowRead(Caller caller) {
        if (caller.actor() != Actor.CUSTOMER) caller.require(Permission.ORDER_MANAGE);
    }

    @PreAuthorize("isAuthenticated() and @orderAccess.allows(#p0, 'READ')")
    public Order get(Caller caller, UUID id) {
        allowRead(caller);
        return scoped(caller, store.find(caller.scope(), id));
    }

    @PreAuthorize("isAuthenticated() and @orderAccess.allows(#p0, 'READ')")
    public List<Order> list(Caller caller, Status status) {
        allowRead(caller);
        UUID session = caller.actor() == Actor.CUSTOMER ? caller.id() : null;
        return store.list(caller.scope(), session, status).stream()
                .filter(o -> caller.scope().equals(o.scope()))
                .filter(o -> session == null || session.equals(o.sessionId()))
                .filter(o -> status == null || status == o.status()).toList();
    }

    private static String reason(String value) {
        if (value == null || value.strip().length() < 3 || value.strip().length() > 200)
            throw Failure.invalid();
        return value.strip();
    }

    private static void writable(Caller caller) {
        if (caller.readOnly()) throw Failure.forbidden();
    }

    private Change start(Caller caller, UUID id, Status... allowed) {
        writable(caller);
        caller.require(Permission.ORDER_MANAGE);
        Order order = get(caller, id);
        if (!List.of(allowed).contains(order.status())) throw Failure.conflict();
        return new Change(caller, order);
    }

    @PreAuthorize("isAuthenticated() and @orderAccess.allows(#p0, 'ORDER_MANAGE')")
    public Order accept(Caller caller, UUID id) {
        var change = start(caller, id, PLACED);
        change.transition(ACCEPTED, Actor.STAFF, null);
        change.tickets = TicketService.split(change.order, change.now);
        change.tickets.forEach(t -> change.emit("ticket.created", t));
        var result = change.save(stockEnabled ? StockAction.RESERVE : StockAction.NONE);
        metrics.accepted();
        return result;
    }

    @PreAuthorize("isAuthenticated() and @orderAccess.allows(#p0, 'ORDER_MANAGE')")
    public Order reject(Caller caller, UUID id, String explanation) {
        var change = start(caller, id, PLACED);
        change.transition(REJECTED, Actor.STAFF, reason(explanation));
        var result = change.save(StockAction.NONE);
        metrics.rejected();
        return result;
    }

    @PreAuthorize("isAuthenticated() and @orderAccess.allows(#p0, 'CANCEL')")
    public Order cancel(Caller caller, UUID id, String explanation) {
        writable(caller);
        allowRead(caller);
        boolean staff = caller.actor() == Actor.STAFF;
        UUID session = store.sessionForOrder(caller.scope(), id)
                .filter(s -> staff || caller.id().equals(s)).orElseThrow(Failure::missing);
        guard.check(caller.scope().tenantId(), session, !staff);
        var order = get(caller, id);
        if (!session.equals(order.sessionId())) throw Failure.conflict();
        if (order.payment().status() == PaymentStatus.PAID)
            throw new Failure(409, "INVALID_ORDER_TRANSITION", "Paid orders are refunded, not cancelled");
        if (order.paymentInFlight() || order.payment().status() == PaymentStatus.PROCESSING)
            throw new Failure(409, "PAYMENT_IN_FLIGHT", "Payment in progress");
        if (order.status() != PLACED && !(staff && (order.status() == ACCEPTED || order.status() == PREPARING)))
            throw Failure.conflict();
        var change = new Change(caller, order);
        change.transition(CANCELLED, caller.actor(), staff ? reason(explanation) : null);
        change.tickets = order.tickets().stream().map(t -> t.move(Stage.CANCELLED, change.now)).toList();
        change.tickets.forEach(t -> change.emit("ticket.cancelled", t));
        return change.save(stockEnabled && order.status() != PLACED ? StockAction.RESTORE : StockAction.NONE);
    }

    @PreAuthorize("isAuthenticated() and @orderAccess.allows(#p0, 'ORDER_MANAGE')")
    public Order served(Caller caller, UUID id) {
        var change = start(caller, id, READY);
        change.transition(SERVED, Actor.STAFF, null);
        if (OrderCompletionService.eligible(change.order)) change.transition(COMPLETED, Actor.SYSTEM, null);
        return change.save(StockAction.NONE);
    }

    // Payment and session-close consumers can replay this hook safely.
    public void completeIfEligible(Scope scope, UUID id) {
        var system = new Caller(scope, Actor.SYSTEM, id, false, Set.of(), false, Set.of());
        var order = scoped(system, store.find(scope, id));
        if (order.status() != SERVED || !OrderCompletionService.eligible(order)) return;
        var change = new Change(system, order);
        change.transition(COMPLETED, Actor.SYSTEM, null);
        change.save(StockAction.NONE);
    }

    @PreAuthorize("isAuthenticated() and @orderAccess.allows(#p0, 'TICKET_WORK')")
    public Ticket advance(Caller caller, UUID id, Stage next) {
        return move(caller, id, next, false, null);
    }

    @PreAuthorize("isAuthenticated() and @orderAccess.allows(#p0, 'OPS_RECOVER')")
    public Ticket reset(Caller caller, UUID id, String explanation) {
        return move(caller, id, null, true, explanation);
    }

    private Ticket move(Caller caller, UUID id, Stage next, boolean reset, String explanation) {
        writable(caller);
        caller.require(reset ? Permission.OPS_RECOVER : Permission.TICKET_WORK);
        var order = scoped(caller, store.byTicket(caller.scope(), id));
        var tickets = new ArrayList<>(order.tickets());
        var ticket = tickets.stream().filter(t -> t.ticketId().equals(id)).findFirst().orElseThrow(Failure::missing);
        if (!caller.assigned(ticket.department())) throw Failure.forbidden();
        if (order.status() != ACCEPTED && order.status() != PREPARING && !(reset && order.status() == READY))
            throw Failure.conflict();
        var change = new Change(caller, order);
        if (!reset && next == null) throw Failure.invalid();
        var updated = TicketService.advance(ticket, next, reset, change.now);
        tickets.set(tickets.indexOf(ticket), updated);
        change.tickets = tickets;
        if (reset) {
            change.audit.add(new Audit("RECOVERY_ACTION", id, reason(explanation)));
            if (order.status() == READY) change.transition(PREPARING, Actor.STAFF, explanation.strip());
        } else {
            if (order.status() == ACCEPTED) change.transition(PREPARING, Actor.SYSTEM, null);
            if (next == Stage.READY) {
                change.emit("ticket.ready", updated);
                if (tickets.stream().allMatch(t -> t.status() == Stage.READY || t.status() == Stage.CANCELLED))
                    change.transition(READY, Actor.SYSTEM, null);
            }
        }
        change.save(StockAction.NONE);
        return updated;
    }

    @PreAuthorize("isAuthenticated() and @orderAccess.allows(#p0, 'TICKET_WORK')")
    public TicketService.Queue queue(Caller caller) {
        caller.require(Permission.TICKET_WORK);
        Instant now = clock.instant();
        var orders = store.queueOrders(caller, now.minus(Duration.ofMinutes(10)));
        var queue = TicketService.queue(caller, orders, now, lateAfter);
        var late = new HashSet<UUID>();
        for (var card : queue.tickets().get(Stage.NEW)) {
            if (card.late()) late.add(card.ticketId());
        }
        if (!late.isEmpty()) metrics.late(store.claimLateTickets(caller.scope(), late));
        return queue;
    }

    @PreAuthorize("isAuthenticated() and @orderAccess.allows(#p0, 'STAFF_USER_MANAGE')")
    public Set<String> departments(Caller caller, UUID staff) {
        caller.require(Permission.STAFF_USER_MANAGE);
        return store.departments(caller.scope(), staff);
    }

    @PreAuthorize("isAuthenticated() and @orderAccess.allows(#p0, 'STAFF_USER_MANAGE')")
    public void assign(Caller caller, UUID staff, Set<String> departments) {
        writable(caller);
        caller.require(Permission.STAFF_USER_MANAGE);
        if (departments == null || departments.stream().anyMatch(d -> d == null || d.isBlank()
                || d.length() > 40 || !d.equals(d.strip()) || d.chars().anyMatch(Character::isISOControl)))
            throw Failure.invalid();
        store.assign(caller, staff, Set.copyOf(departments));
    }

    private void requireStock(Caller caller) {
        caller.require(Permission.STOCK_MANAGE);
        if (!stockEnabled) throw new Failure(404, "NOT_FOUND", "Stock management is disabled");
    }

    @PreAuthorize("isAuthenticated() and @orderAccess.allows(#p0, 'STOCK_MANAGE')")
    public List<Stock> stock(Caller caller, UUID venueId) {
        requireStock(caller);
        if (!caller.scope().venueId().equals(venueId)) throw Failure.forbidden();
        return store.stock(caller.scope());
    }

    @PreAuthorize("isAuthenticated() and @orderAccess.allows(#p0, 'STOCK_MANAGE')")
    public void setStock(Caller caller, UUID id, Integer quantity) {
        writable(caller);
        requireStock(caller);
        if (quantity == null) throw Failure.invalid();
        store.setStock(caller, new Stock(id, quantity));
    }

    @PreAuthorize("isAuthenticated() and @orderAccess.allows(#p0, 'STOCK_MANAGE')")
    public void removeStockLimit(Caller caller, UUID id) {
        writable(caller);
        requireStock(caller);
        store.removeStockLimit(caller, id);
    }

    public String cutoffRule(Scope scope) {
        return store.cutoffRule(scope).orElse("UNTIL_ACCEPTED");
    }

    private final class Change {
        final Caller caller;
        final Order order;
        final Instant now = clock.instant();
        final List<Audit> audit = new ArrayList<>();
        final List<Event> events = new ArrayList<>();
        final List<History> history;
        List<Ticket> tickets;
        Status status;

        Change(Caller caller, Order order) {
            this.caller = caller;
            this.order = order;
            history = new ArrayList<>(order.history());
            tickets = order.tickets();
            status = order.status();
        }

        void transition(Status to, Actor actor, String why) {
            UUID actorId = actor == Actor.SYSTEM ? null : caller.id();
            history.add(new History(status, to, actor, actorId, why, now));
            status = to;
            if (to == ACCEPTED || to == REJECTED || to == CANCELLED) {
                audit.add(new Audit("ORDER_" + to, null, why));
                events.add(new Event("order." + to.name().toLowerCase(Locale.ROOT), order.orderId(), null, to.name()));
            } else {
                audit.add(new Audit("ORDER_STATUS_CHANGED", null, why));
            }
            events.add(new Event("order.status_changed", order.orderId(), null, to.name()));
        }

        void emit(String type, Ticket ticket) {
            events.add(new Event(type, order.orderId(), ticket.ticketId(), ticket.status().name()));
        }

        Order save(StockAction stock) {
            var result = new Order(order.scope(), order.sessionId(), order.orderId(), order.orderNumber(),
                    order.resource(), order.version() + 1, status, order.totalPaise(), order.currency(),
                    order.items(), tickets, history, order.payment(), order.sessionClosed(),
                    order.paymentInFlight(), order.placedAt(), now, order.aiSuggestion());
            store.commit(caller, order.version(), result, List.copyOf(audit), List.copyOf(events), stock);
            return result;
        }
    }
}
