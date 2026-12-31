package com.venuenexus.orders.service;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static com.venuenexus.orders.service.Orders.*;

/** All reads must constrain both tenant and venue. Lock session/payment state for mutations. */
public interface OrderStore {
    // Scalar lookup only. The payment guard must lock the session before loading mutable order state.
    Optional<UUID> sessionForOrder(Scope scope, UUID orderId);
    Optional<Order> find(Scope scope, UUID orderId);
    Optional<Order> byTicket(Scope scope, UUID ticketId);
    List<Order> list(Scope scope, UUID sessionId, Status status);

    default List<Order> queueOrders(Caller caller, java.time.Instant since) {
        return list(caller.scope(), null, null);
    }

    /**
     * Compare version and atomically persist the order, ticket links, history, audit, stock
     * and outbox in the caller's transaction. Throw Failure.conflict() on stale version.
     * Reserve only tracked items on acceptance and restore only the recorded reservations.
     */
    void commit(Caller caller, long expectedVersion, Order order, List<Audit> audit,
                List<Event> events, StockAction stock);

    enum StockAction { NONE, RESERVE, RESTORE }

    Set<String> departments(Scope scope, UUID staffId);
    // Validate venue membership and department codes and audit the change.
    void assign(Caller caller, UUID staffId, Set<String> departments);
    List<Stock> stock(Scope scope);
    void setStock(Caller caller, Stock stock);
    void removeStockLimit(Caller caller, UUID menuItemId);

    /** Atomically claim previously uncounted late tickets in this scope. Return the new count. */
    int claimLateTickets(Scope scope, Set<UUID> ticketIds);
    Optional<String> cutoffRule(Scope scope);
}
