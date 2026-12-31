package com.venuenexus.payment.service;

import com.venuenexus.payment.adapter.PaymentStatusQueryAdapter;
import com.venuenexus.payment.entity.Payment;
import com.venuenexus.payment.entity.PaymentProviderType;
import com.venuenexus.payment.entity.PaymentStatus;
import com.venuenexus.payment.provider.PaymentProvider;
import com.venuenexus.payment.repository.PaymentRepository;
import com.venuenexus.port.PaymentStatusQueryPort.BeforeCloseResolution;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Objects;

/**
 * Consults the external payment provider before allowing a supervisor to force-close a
 * session with a {@code PROCESSING} payment (TR-3-11).
 */
@Component
public class PaymentProcessingProbe implements PaymentStatusQueryAdapter.ProcessingPaymentProbe {

    private final PaymentProvider paymentProvider;
    private final PaymentRepository paymentRepository;
    private final Clock clock;

    public PaymentProcessingProbe(
            PaymentProvider paymentProvider,
            PaymentRepository paymentRepository,
            Clock clock
    ) {
        this.paymentProvider = Objects.requireNonNull(paymentProvider, "paymentProvider must not be null");
        this.paymentRepository = Objects.requireNonNull(paymentRepository, "paymentRepository must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    @Override
    public BeforeCloseResolution resolve(Payment processingPayment) {
        if (processingPayment == null || processingPayment.getStatus() != PaymentStatus.PROCESSING) {
            return BeforeCloseResolution.NOT_CAPTURED;
        }
        if (processingPayment.getProvider() == PaymentProviderType.OFFLINE) {
            return BeforeCloseResolution.UNKNOWN;
        }
        String providerPaymentId = processingPayment.getProviderPaymentId();
        if (providerPaymentId == null || providerPaymentId.isBlank()) {
            return BeforeCloseResolution.UNKNOWN;
        }

        PaymentProvider.ProviderPayment providerPayment = paymentProvider.fetchPayment(providerPaymentId);
        if (providerPayment == null || providerPayment.status() == null) {
            return BeforeCloseResolution.UNKNOWN;
        }

        String status = providerPayment.status().trim().toLowerCase();
        if ("captured".equals(status)) {
            return BeforeCloseResolution.CAPTURED;
        }
        if ("failed".equals(status)) {
            processingPayment.setStatus(PaymentStatus.FAILED);
            processingPayment.setStatusChangedAt(OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC));
            paymentRepository.save(processingPayment);
            return BeforeCloseResolution.NOT_CAPTURED;
        }
        return BeforeCloseResolution.UNKNOWN;
    }
}
