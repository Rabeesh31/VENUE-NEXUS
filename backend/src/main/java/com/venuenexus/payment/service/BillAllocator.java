package com.venuenexus.payment.service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Allocates the full outstanding payment amount across unpaid session orders oldest first (TRD 3.2).
 */
public final class BillAllocator {

    private BillAllocator() {
    }

    public record UnpaidOrder(UUID orderId, long unpaidPaise) {
    }

    public record Allocation(UUID orderId, long amountPaise) {
    }

    /** {@code ordersOldestFirst} must already exclude CANCELLED and REJECTED orders. */
    public static List<Allocation> allocate(long outstandingPaise, List<UnpaidOrder> ordersOldestFirst) {
        if (outstandingPaise <= 0) {
            throw new IllegalArgumentException("Nothing to pay");
        }
        long remaining = outstandingPaise;
        List<Allocation> result = new ArrayList<>();
        for (UnpaidOrder order : ordersOldestFirst) {
            long amount = Math.min(remaining, order.unpaidPaise());
            if (amount > 0) {
                result.add(new Allocation(order.orderId(), amount));
                remaining -= amount;
            }
        }
        if (remaining != 0) {
            throw new IllegalStateException("Orders do not cover the outstanding amount");
        }
        return result;
    }
}
