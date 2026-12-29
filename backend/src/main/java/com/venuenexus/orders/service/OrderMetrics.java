package com.venuenexus.orders.service;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

final class OrderMetrics {
    private final Counter accepted;
    private final Counter rejected;
    private final Counter late;

    OrderMetrics(MeterRegistry registry) {
        accepted = registry.counter("order_accepted_total");
        rejected = registry.counter("order_rejected_total");
        late = registry.counter("ticket_late_total");
    }

    void accepted() { increment(accepted, 1); }
    void rejected() { increment(rejected, 1); }
    void late(int count) { increment(late, count); }

    private static void increment(Counter counter, int count) {
        if (count <= 0) return;
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            counter.increment(count);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() { counter.increment(count); }
        });
    }
}
