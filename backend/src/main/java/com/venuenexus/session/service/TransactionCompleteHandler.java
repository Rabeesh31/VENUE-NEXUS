package com.venuenexus.session.service;

import com.venuenexus.port.LocationSettingsQueryPort;
import com.venuenexus.port.SessionBillPort;
import com.venuenexus.session.api.SessionView;
import com.venuenexus.session.entity.CustomerSession;
import com.venuenexus.session.entity.SessionState;
import com.venuenexus.session.repository.CustomerSessionRepository;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Automatic logout handler invoked by the Payment module inside the SAME database
 * transaction that marks a payment {@code PAID}.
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
        this.sessionRepository = Objects.requireNonNull(sessionRepository, "sessionRepository must not be null");
        this.sessionService = Objects.requireNonNull(sessionService, "sessionService must not be null");
        this.sessionBillPort = sessionBillPort;
        this.paymentInFlightGuard = Objects.requireNonNull(paymentInFlightGuard, "paymentInFlightGuard must not be null");
        this.locationSettingsQueryPort = Objects.requireNonNull(
                locationSettingsQueryPort, "locationSettingsQueryPort must not be null");
    }

    @Autowired
    public TransactionCompleteHandler(
            CustomerSessionRepository sessionRepository,
            SessionService sessionService,
            ObjectProvider<SessionBillPort> sessionBillPortProvider,
            PaymentInFlightGuard paymentInFlightGuard,
            LocationSettingsQueryPort locationSettingsQueryPort
    ) {
        this(
                sessionRepository,
                sessionService,
                sessionBillPortProvider != null ? sessionBillPortProvider.getIfAvailable() : null,
                paymentInFlightGuard,
                locationSettingsQueryPort
        );
    }

    /**
     * Closes the session as {@code ENDED_PAID} ({@code PAID}) when the venue trigger is
     * {@code TRANSACTION_COMPLETE}, {@code SessionBillPort.outstanding(tenantId, sessionId) == 0},
     * no payment is {@code PROCESSING}, and the session is {@code ACTIVE}.
     *
     * <p>If the session is already closed or revoked (e.g. late webhook capture), returns empty safely.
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

        if (sessionBillPort == null || sessionBillPort.outstanding(tenantId, sessionId) != 0L) {
            return Optional.empty();
        }

        return Optional.of(sessionService.endAfterPayment(tenantId, sessionId));
    }
}
