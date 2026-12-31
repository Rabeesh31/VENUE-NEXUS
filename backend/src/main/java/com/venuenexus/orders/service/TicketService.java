package com.venuenexus.orders.service;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

import static com.venuenexus.orders.service.Orders.*;

public final class TicketService {
    private TicketService() {}

    static List<Ticket> split(Order order, Instant now) {
        if (order.items().isEmpty() || !order.tickets().isEmpty()) throw Failure.conflict();
        var groups = order.items().stream().collect(
                Collectors.groupingBy(Item::department, LinkedHashMap::new, Collectors.toList()));
        return groups.entrySet().stream().map(e -> new Ticket(UUID.randomUUID(), e.getKey(),
                Stage.NEW, now, now, e.getValue())).toList();
    }

    static Ticket advance(Ticket ticket, Stage requested, boolean reset, Instant now) {
        Stage next = switch (ticket.status()) {
            case NEW -> reset ? null : Stage.PREPARING;
            case PREPARING -> reset ? Stage.NEW : Stage.READY;
            case READY -> reset ? Stage.PREPARING : null;
            case CANCELLED -> null;
        };
        if (next == null || (!reset && requested != next)) throw Failure.conflict();
        return ticket.move(next, now);
    }

    public record Card(UUID ticketId, UUID orderId, String orderNumber, String resource,
                       String department, Stage status, List<Item> items, long ageMinutes,
                       boolean late, String aiSuggestion) {}
    public record Queue(Map<Stage, List<Card>> tickets, List<Card> recentlyCancelled) {}

    static boolean late(Ticket ticket, Instant now, Duration threshold) {
        return ticket.status() == Stage.NEW && ticket.updatedAt().plus(threshold).isBefore(now);
    }

    static Queue queue(Caller caller, List<Order> orders, Instant now, Duration threshold) {
        var groups = new EnumMap<Stage, List<Card>>(Stage.class);
        for (Stage stage : List.of(Stage.NEW, Stage.PREPARING, Stage.READY)) {
            groups.put(stage, new ArrayList<>());
        }
        var cancelled = new ArrayList<Card>();
        for (Order order : orders) {
            if (!caller.scope().equals(order.scope()) || order.status() == Status.SERVED
                    || order.status() == Status.COMPLETED) continue;
            for (Ticket t : order.tickets()) {
                if (!caller.assigned(t.department())) continue;
                boolean late = late(t, now, threshold);
                var card = new Card(t.ticketId(), order.orderId(), order.orderNumber(), order.resource(),
                        t.department(), t.status(), t.items(), Duration.between(t.createdAt(), now).toMinutes(),
                        late, order.aiSuggestion());
                if (t.status() != Stage.CANCELLED) groups.get(t.status()).add(card);
                else if (t.updatedAt().isAfter(now.minus(Duration.ofMinutes(10)))) cancelled.add(card);
            }
        }
        var priority = Comparator.comparing(Card::late).reversed()
                .thenComparing(Comparator.comparingLong(Card::ageMinutes).reversed())
                .thenComparing(Card::ticketId);
        groups.values().forEach(cards -> cards.sort(priority));
        return new Queue(groups, cancelled);
    }
}
