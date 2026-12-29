package com.venuenexus.orders.service;

import static com.venuenexus.orders.service.Orders.*;

import com.venuenexus.port.OrderCompletionPort;
import com.venuenexus.session.repository.CustomerSessionRepository;
import java.util.UUID;
import org.springframework.transaction.annotation.Transactional;

public class OrderCompletionService implements OrderCompletionPort {
    private final CustomerSessionRepository sessions;
    private final OrderStore store;
    private final OrderWorkflowService workflow;

    OrderCompletionService(CustomerSessionRepository sessions, OrderStore store, OrderWorkflowService workflow) {
        this.sessions = sessions;
        this.store = store;
        this.workflow = workflow;
    }

    @Override
    @Transactional
    public void completeServedOrders(UUID tenantId, UUID sessionId) {
        var session = sessions.findByTenantIdAndId(tenantId, sessionId).orElseThrow(Failure::missing);
        var scope = new Scope(tenantId, session.getVenueId());
        for (var order : store.list(scope, sessionId, Status.SERVED)) {
            if (scope.equals(order.scope()) && sessionId.equals(order.sessionId()) && order.status() == Status.SERVED) {
                workflow.completeIfEligible(scope, order.orderId());
            }
        }
    }

    static boolean eligible(Order order) {
        return order.sessionClosed() || order.payment().status() == PaymentStatus.PAID && order.payment().fullyCovered();
    }
}
