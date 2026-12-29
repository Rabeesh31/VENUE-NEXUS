package com.venuenexus.orders.service;

import java.util.*;
import static com.venuenexus.orders.service.Orders.*;

/** Pure operations for the store to apply under transaction locks. Missing items are untracked. */
public final class StockLedger {
    private StockLedger() {}

    public record Reservation(Map<UUID, Integer> remaining, Map<UUID, Integer> reserved) {
        public Reservation {
            remaining = Map.copyOf(remaining);
            reserved = Map.copyOf(reserved);
        }
    }

    public static Reservation reserve(Map<UUID, Integer> current, List<Item> items) {
        var remaining = new HashMap<>(current);
        var reserved = new HashMap<UUID, Integer>();
        for (Item item : items) {
            var id = item.menuItemId();
            if (!remaining.containsKey(id)) continue;
            int available = remaining.get(id);
            if (available < item.quantity())
                throw new Failure(409, "OUT_OF_STOCK", "Insufficient stock");
            remaining.put(id, available - item.quantity());
            reserved.merge(id, item.quantity(), Math::addExact);
        }
        return new Reservation(remaining, reserved);
    }

    public static Map<UUID, Integer> restore(Map<UUID, Integer> current, Map<UUID, Integer> reserved) {
        var result = new HashMap<>(current);
        // A limit removed after acceptance must stay unlimited on cancellation.
        reserved.forEach((id, quantity) ->
                result.computeIfPresent(id, (key, count) -> Math.addExact(count, quantity)));
        return Map.copyOf(result);
    }
}
