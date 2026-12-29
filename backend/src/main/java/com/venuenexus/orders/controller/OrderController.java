package com.venuenexus.orders.controller;

import com.venuenexus.common.error.ApiError;
import com.venuenexus.common.filter.TraceIdFilter;
import com.venuenexus.orders.service.*;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import static com.venuenexus.orders.service.Orders.*;

@RestController
@RequestMapping("/api/v1")
@ConditionalOnProperty(name = "venue.orders.enabled", havingValue = "true")
public class OrderController {
    private final OrderWorkflowService workflow;
    private final OrderAccess access;
    private final OrderPlacementService placement;

    public OrderController(OrderWorkflowService workflow, OrderAccess access) {
        this(workflow,access,null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public OrderController(OrderWorkflowService workflow, OrderAccess access, OrderPlacementService placement) {
        this.workflow = workflow;
        this.access = access;
        this.placement = placement;
    }

    private Caller caller(Actor expected) {
        Caller caller = access.current();
        if (caller.actor() != expected) throw Failure.forbidden();
        return caller;
    }

    private Caller staff() { return caller(Actor.STAFF); }
    private Caller customer() { return caller(Actor.CUSTOMER); }

    public record Reason(String reason) {}
    public record Move(Stage status) {}
    public record Departments(Set<String> departments) {}
    public record Placement(List<OrderPlacementService.Line> items) {}
    public record Line(String name, int quantity, String notes) {}

    // Customer responses deliberately exclude internal history, staff identifiers and payment IDs.
    public record Tracking(UUID orderId, String orderNumber, Status status, String rejectedReason,
                           String cancelReason, long totalPaise, String currency, List<Line> items,
                           Instant placedAt, Instant updatedAt, PaymentStatus paymentStatus,
                           boolean paymentInFlight, boolean withinCutoff) {
        static Tracking from(Order o, String cutoff, boolean readOnly) {
            return new Tracking(o.orderId(), o.orderNumber(), o.status(), o.reason(Status.REJECTED),
                    o.reason(Status.CANCELLED), o.totalPaise(), o.currency(), o.items().stream()
                    .map(i -> new Line(i.name(), i.quantity(), i.notes())).toList(),
                    o.placedAt(), o.updatedAt(), o.payment().status(), o.paymentInFlight(),
                    !readOnly && o.withinCutoff(cutoff));
        }
    }

    public record Detail(UUID orderId, String orderNumber, String resource, Status status, Instant placedAt,
                         Instant updatedAt, long totalPaise, String currency,
                         List<Item> items, List<Ticket> tickets, List<History> history, Payment payment, boolean paymentInFlight,
                         String aiSuggestion) {
        static Detail from(Order o) {
            return new Detail(o.orderId(), o.orderNumber(), o.resource(), o.status(), o.placedAt(),
                    o.updatedAt(), o.totalPaise(), o.currency(), o.items(), o.tickets(),
                    o.history().stream().map(Detail::publicHistory).toList(), o.payment(), o.paymentInFlight(), o.aiSuggestion());
        }

        private static History publicHistory(History h) {
            // Customer actor IDs refer to sessions and must stay internal.
            return h.actorType() == Actor.STAFF ? h :
                    new History(h.from(), h.to(), h.actorType(), null, h.reason(), h.at());
        }
    }

    @PostMapping("/customer/orders")
    @ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    public OrderPlacementService.Result place(@RequestHeader(value="Idempotency-Key",required=false) String key,
                                               @RequestBody Placement request) {
        return placement.place(customer(),key,request.items());
    }

    @GetMapping("/customer/orders")
    public Map<String, List<Tracking>> tracking() {
        var caller = customer();
        String cutoff = workflow.cutoffRule(caller.scope());
        return Map.of("orders", workflow.list(caller, null).stream()
                .map(o -> Tracking.from(o, cutoff, caller.readOnly())).toList());
    }

    @GetMapping("/customer/orders/{id}")
    public Tracking tracking(@PathVariable UUID id) {
        var caller = customer();
        return Tracking.from(workflow.get(caller, id), workflow.cutoffRule(caller.scope()), caller.readOnly());
    }

    @PostMapping("/customer/orders/{id}/cancel")
    public Tracking cancelMine(@PathVariable UUID id) {
        var caller = customer();
        return Tracking.from(workflow.cancel(caller, id, null), workflow.cutoffRule(caller.scope()), false);
    }

    @GetMapping("/staff/orders")
    public Map<String, List<Detail>> orders(@RequestParam(required = false) Status status) {
        return Map.of("orders", workflow.list(staff(), status).stream().map(Detail::from).toList());
    }

    @GetMapping("/staff/orders/{id}")
    public Detail order(@PathVariable UUID id) {
        return Detail.from(workflow.get(staff(), id));
    }

    @PostMapping("/staff/orders/{id}/accept")
    public Detail accept(@PathVariable UUID id) {
        return Detail.from(workflow.accept(staff(), id));
    }

    @PostMapping("/staff/orders/{id}/reject")
    public Detail reject(@PathVariable UUID id, @RequestBody Reason reason) {
        return Detail.from(workflow.reject(staff(), id, reason.reason()));
    }

    @PostMapping("/staff/orders/{id}/cancel")
    public Detail cancel(@PathVariable UUID id, @RequestBody Reason reason) {
        return Detail.from(workflow.cancel(staff(), id, reason.reason()));
    }

    @PostMapping("/staff/orders/{id}/served")
    public Detail served(@PathVariable UUID id) {
        return Detail.from(workflow.served(staff(), id));
    }

    @GetMapping("/staff/department-queue")
    public TicketService.Queue queue() { return workflow.queue(staff()); }

    @PostMapping("/staff/tickets/{id}/status")
    public Ticket advance(@PathVariable UUID id, @RequestBody Move move) {
        return workflow.advance(staff(), id, move.status());
    }

    @PostMapping("/staff/tickets/{id}/reset")
    public Ticket reset(@PathVariable UUID id, @RequestBody Reason reason) {
        return workflow.reset(staff(), id, reason.reason());
    }

    @GetMapping("/staff/users/{id}/departments")
    public Departments departments(@PathVariable UUID id) {
        return new Departments(workflow.departments(staff(), id));
    }

    @PutMapping("/staff/users/{id}/departments")
    public void assign(@PathVariable UUID id, @RequestBody Departments body) {
        workflow.assign(staff(), id, body.departments());
    }

    @GetMapping("/staff/stock")
    public List<Stock> stock(@RequestParam UUID venueId) {
        return workflow.stock(staff(), venueId);
    }

    @PutMapping("/staff/stock/{id}")
    public void stock(@PathVariable UUID id, @RequestBody Map<String,Object> body) {
        var caller = staff();
        if (body.size() != 1) throw Failure.invalid();
        Object quantity = body.get("quantity");
        if (Boolean.TRUE.equals(body.get("unlimited")) || (body.containsKey("quantity") && quantity == null)) {
            workflow.removeStockLimit(caller, id);
        } else if (quantity instanceof Integer count) {
            workflow.setStock(caller, id, count);
        } else {
            throw Failure.invalid();
        }
    }

    @ExceptionHandler(Failure.class)
    public ResponseEntity<ApiError> failure(Failure failure, HttpServletRequest request) {
        return ResponseEntity.status(failure.http).body(new ApiError(failure.http, failure.code,
                failure.getMessage(), request.getRequestURI(), TraceIdFilter.getCurrentTraceId(), List.of()));
    }
}
