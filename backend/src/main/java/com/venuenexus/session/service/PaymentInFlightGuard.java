package com.venuenexus.session.service;

import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.port.PaymentStatusQueryPort;
import com.venuenexus.session.entity.SessionState;
import com.venuenexus.session.entity.CustomerSession;
import com.venuenexus.session.repository.CustomerSessionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;
import java.util.UUID;

/**
 * Single guard enforcing the Sprint 3 payment-in-flight rule (FR-3-10, BR-S3-03, BR-S3-07, Step 3.2).
 *
 * <p>Reads authoritative {@code PROCESSING} payment state from the database via
 * {@link PaymentStatusQueryPort}. Never queries payment repositories directly.
 *
 * <p>To close the checkout-vs-session-close race condition, callers mutating session/order/cancel
 * state acquire a {@code SELECT ... FOR UPDATE} lock on the same {@code customer_session} row
 * before checking in-flight status.
 */
@Service
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "venue.orders.enabled", havingValue = "true")
public class PaymentInFlightGuard {

    private final PaymentStatusQueryPort paymentStatusQueryPort;
    private final CustomerSessionRepository sessionRepository;

    public PaymentInFlightGuard(
            PaymentStatusQueryPort paymentStatusQueryPort,
            CustomerSessionRepository sessionRepository
    ) {
        this.paymentStatusQueryPort = Objects.requireNonNull(paymentStatusQueryPort);
        this.sessionRepository = Objects.requireNonNull(sessionRepository);
    }

    /**
     * Checks database state without throwing — used by idle-expiry jobs and request-time expiry checks
     * to SKIP sessions that have a {@code PROCESSING} payment.
     */
    public boolean isPaymentInFlight(UUID sessionId) {
        Objects.requireNonNull(sessionId, "sessionId must not be null");
        return paymentStatusQueryPort.hasProcessingPayment(sessionId);
    }

    /**
     * Refuses End Session, new order placement, and customer/staff order cancellation with
     * {@code 409 PAYMENT_IN_FLIGHT} when a {@code PROCESSING} payment exists.
     */
    public void assertNoPaymentInFlight(UUID sessionId) {
        if (isPaymentInFlight(sessionId)) {
            throw new ApiException(
                    ErrorCode.PAYMENT_IN_FLIGHT,
                    "A payment is currently processing. Please wait until confirmation completes."
            );
        }
    }

    /**
     * Shared locked entry point for Ashwin's new-order placement and customer/staff cancellation:
     * locks the {@code customer_session} row ({@code FOR UPDATE}), verifies {@code ACTIVE} when required,
     * and throws {@code 409 PAYMENT_IN_FLIGHT} if a payment is {@code PROCESSING}.
     */
    @Transactional
    public CustomerSession lockSessionAndAssertNoPaymentInFlight(
            UUID tenantId,
            UUID sessionId,
            boolean requireActive
    ) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(sessionId, "sessionId must not be null");
        CustomerSession session = sessionRepository.lockByTenantIdAndId(tenantId, sessionId)
                .orElseThrow(() -> new ApiException(ErrorCode.SESSION_NOT_FOUND, "Session not found"));
        if (requireActive && session.getState() != SessionState.ACTIVE) {
            throw new ApiException(ErrorCode.SESSION_NOT_ACTIVE, "Customer session is not active");
        }
        assertNoPaymentInFlight(sessionId);
        return session;
    }

    /**
     * Convenience hook for Ashwin's order placement while session must be ACTIVE and no payment PROCESSING.
     */
    @Transactional
    public void guardNewOrder(UUID tenantId, UUID sessionId) {
        lockSessionAndAssertNoPaymentInFlight(tenantId, sessionId, true);
    }

    /**
     * Convenience hook for customer/staff order cancellation while no payment is PROCESSING.
     */
    @Transactional
    public void guardOrderCancellation(UUID tenantId, UUID sessionId, boolean requireActiveSession) {
        lockSessionAndAssertNoPaymentInFlight(tenantId, sessionId, requireActiveSession);
    }
}
