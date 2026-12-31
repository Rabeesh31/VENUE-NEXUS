package com.venuenexus.orders.service;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class Orders {
    private Orders() {}

    public enum Status { PLACED, ACCEPTED, PREPARING, READY, SERVED, COMPLETED, CANCELLED, REJECTED }
    public enum Stage { NEW, PREPARING, READY, CANCELLED }
    public enum PaymentStatus { UNPAID, PROCESSING, PAID }
    public enum Permission { ORDER_MANAGE, TICKET_WORK, OPS_RECOVER, STOCK_MANAGE, STAFF_USER_MANAGE }
    public enum Actor { STAFF, CUSTOMER, SYSTEM }

    public record Scope(UUID tenantId, UUID venueId) {
        public Scope {
            java.util.Objects.requireNonNull(tenantId);
            java.util.Objects.requireNonNull(venueId);
        }
    }

    // Created by the trusted authentication adapter, never from a request body.
    public record Caller(Scope scope, Actor actor, UUID id, boolean readOnly,
                         Set<Permission> permissions, boolean allDepartments, Set<String> departments) {
        public Caller {
            java.util.Objects.requireNonNull(scope);
            java.util.Objects.requireNonNull(actor);
            java.util.Objects.requireNonNull(id);
            permissions = Set.copyOf(permissions);
            departments = Set.copyOf(departments);
        }

        public void require(Permission permission) {
            if (actor != Actor.STAFF || !permissions.contains(permission)) throw Failure.forbidden();
        }

        public boolean assigned(String department) {
            return allDepartments || departments.contains(department);
        }
    }

    public record Item(UUID orderItemId, UUID menuItemId, String department, String name,
                       int quantity, String notes) {
        public Item {
            if (quantity <= 0 || department == null || department.isBlank()) throw Failure.invalid();
        }
    }

    public record Ticket(UUID ticketId, String department, Stage status, Instant createdAt,
                         Instant updatedAt, List<Item> items) {
        public Ticket { items = List.copyOf(items); }

        Ticket move(Stage next, Instant now) {
            return new Ticket(ticketId, department, next, createdAt, now, items);
        }
    }

    public record History(Status from, Status to, Actor actorType, UUID actorId, String reason, Instant at) {}
    public record Payment(PaymentStatus status, UUID paymentId, boolean fullyCovered) {
        public Payment(PaymentStatus status, UUID paymentId) {
            this(status, paymentId, status == PaymentStatus.PAID);
        }
        public Payment { java.util.Objects.requireNonNull(status); }
    }

    public record Order(Scope scope, UUID sessionId, UUID orderId, String orderNumber, String resource,
                        long version, Status status, long totalPaise, String currency, List<Item> items,
                        List<Ticket> tickets, List<History> history, Payment payment,
                        boolean sessionClosed, boolean paymentInFlight, Instant placedAt,
                        Instant updatedAt, String aiSuggestion) {
        public Order {
            items = List.copyOf(items);
            tickets = List.copyOf(tickets);
            history = List.copyOf(history);
            java.util.Objects.requireNonNull(payment);
        }

        /** Cutoff applies to changes to this order, not to placing a separate order. */
        public boolean withinCutoff(String rule) {
            if (sessionClosed || paymentInFlight || payment.status()!=PaymentStatus.UNPAID) return false;
            return switch (rule) {
                case "UNTIL_ACCEPTED" -> status == Status.PLACED;
                case "UNTIL_PREPARING" -> status == Status.PLACED || status == Status.ACCEPTED;
                case "NONE" -> status == Status.PLACED || status == Status.ACCEPTED || status == Status.PREPARING;
                default -> false;
            };
        }

        public boolean billable() {
            return status != Status.REJECTED && status != Status.CANCELLED;
        }

        public String reason(Status target) {
            return history.stream().filter(h -> h.to == target).findFirst().map(History::reason).orElse(null);
        }
    }

    public record Event(String type, UUID orderId, UUID ticketId, String status) {}
    public record Audit(String type, UUID ticketId, String reason) {}
    public record Stock(UUID menuItemId, int quantity) {
        public Stock {
            if (quantity < 0) throw Failure.invalid();
        }
        public boolean available() { return quantity > 0; }
    }

    public static class Failure extends RuntimeException {
        public final int http;
        public final String code;

        Failure(int http, String code, String message) {
            super(message);
            this.http = http;
            this.code = code;
        }

        public static Failure forbidden() { return new Failure(403, "FORBIDDEN", "Access denied"); }
        static Failure missing() { return new Failure(404, "NOT_FOUND", "Order or ticket not found"); }
        public static Failure invalid() { return new Failure(400, "VALIDATION_FAILED", "Invalid input"); }
        public static Failure conflict() {
            return new Failure(409, "INVALID_ORDER_TRANSITION", "Status change not allowed");
        }
    }
}
