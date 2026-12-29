package com.venuenexus.orders.service;

import com.venuenexus.port.OpsDataQueryPort.LiveVenueMetrics;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.TreeMap;

import static com.venuenexus.orders.service.Orders.*;

/** Supplies Phase 3's live view with the order and ticket fields; billing owns monetary totals. */
public class OrderOpsMetrics {
    private final OrderStore store;

    OrderOpsMetrics(OrderStore store) {
        this.store = store;
    }

    public LiveVenueMetrics withOrders(Scope scope, Instant now, int lateAfterMinutes, LiveVenueMetrics financial) {
        if (lateAfterMinutes < 1) throw new IllegalArgumentException("Invalid ticket threshold");
        var threshold = Duration.ofMinutes(lateAfterMinutes);
        var counts = new TreeMap<String, Long>();
        long late = 0;
        for (var order : store.list(scope, null, null)) {
            if (!scope.equals(order.scope())) continue;
            counts.merge(order.status().name(), 1L, Long::sum);
            if (order.status() == Status.ACCEPTED || order.status() == Status.PREPARING) {
                late += order.tickets().stream().filter(t -> TicketService.late(t, now, threshold)).count();
            }
        }
        return new LiveVenueMetrics(Map.copyOf(counts), late, financial.unpaidTotalPaise(),
                financial.paidTodayPaise(), financial.failedPaymentsToday(),
                financial.refundsAwaitingApproval(), financial.paymentsNeedingReview());
    }
}
