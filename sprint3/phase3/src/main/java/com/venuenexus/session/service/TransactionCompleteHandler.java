package com.venuenexus.session.service;

import com.venuenexus.port.LocationSettingsQueryPort;
import com.venuenexus.port.SessionBillPort;
import com.venuenexus.session.api.SessionService;
import com.venuenexus.session.api.SessionState;
import com.venuenexus.session.api.SessionView;
import com.venuenexus.session.domain.CustomerSession;
import com.venuenexus.session.repository.CustomerSessionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Automatic logout handler invoked by the Payment module (Monisha) inside the SAME database
 * transaction that marks a payment {@code PAID} (online verification, webhook, or offline settlement).
 */
@Service
public class TransactionCompleteHandler {

    private final CustomerSessionRepository sessionRepository;
    private final SessionService sessionService;
    private final SessionBillPort sessionBillPort;
    private final PaymentInFlightGuard paymentInFlightGuard;
    private final LocationSettingsQueryPort locationSettingsQueryPort;

    public TransactionCompleteHandler(
            CustomerSessionRepository sessionRepository,
            SessionService sessionService,
            SessionBillPort sessionBillPort,
            PaymentInFlightGuard paymentInFlightGuard,
            LocationSettingsQueryPort locationSettingsQueryPort
    ) {
        this.sessionRepository = Objects.requireNonNull(sessionRepository);
        this.sessionService = Objects.requireNonNull(sessionService);
        this.sessionBillPort = Objects.requireNonNull(sessionBillPort);
        this.paymentInFlightGuard = Objects.requireNonNull(paymentInFlightGuard);
        this.locationSettingsQueryPort = Objects.requireNonNull(locationSettingsQueryPort);
    }

    /**
     * Closes the session with {@code endReason = PAID} when all four Sprint 3 conditions hold:
     * trigger is {@code TRANSACTION_COMPLETE}, {@code outstanding == 0}, no payment is
     * {@code PROCESSING}, and the session is {@code ACTIVE}.
     *
     * <p>If the session is already {@code CLOSED} or revoked (late payment), this method returns
     * empty cleanly without mutating anything.
     */
    @Transactional
    public Optional<SessionView> onTransactionComplete(UUID tenantId, UUID sessionId) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(sessionId, "sessionId must not be null");

        CustomerSession session = sessionRepository.lockByTenantIdAndId(tenantId, sessionId).orElse(null);
        if (session == null || session.getState() != SessionState.ACTIVE) {
            return Optional.empty();
        }

        String trigger = locationSettingsQueryPort.getAutoLogoutTrigger(tenantId, session.getVenueId());
        if (!LocationSettingsQueryPort.TRIGGER_TRANSACTION_COMPLETE.equals(trigger)) {
            return Optional.empty();
        }

        if (paymentInFlightGuard.isPaymentInFlight(sessionId)) {
            return Optional.empty();
        }

        if (sessionBillPort.outstanding(sessionId) != 0L) {
            return Optional.empty();
        }

        return Optional.of(sessionService.endAfterPayment(tenantId, sessionId));
    }
}
