package com.venuenexus.payment.port;

import com.venuenexus.payment.entity.Payment;
import com.venuenexus.payment.entity.PaymentProviderType;
import com.venuenexus.payment.entity.PaymentStatus;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Persistence operations exposed to modules collaborating with payments.
 */
public interface PaymentDataPort {

    Optional<Payment> findByTenantIdAndId(UUID tenantId, UUID paymentId);

    Optional<Payment> lockByTenantIdAndId(UUID tenantId, UUID paymentId);

    Optional<Payment> findByProviderAndProviderPaymentId(
            PaymentProviderType provider, String providerPaymentId);

    Optional<Payment> findByTenantIdAndProviderOrderId(UUID tenantId, String providerOrderId);

    List<Payment> findByTenantIdAndStatusAndPaidAtBetweenOrderByPaidAtAsc(
            UUID tenantId, PaymentStatus status, OffsetDateTime from, OffsetDateTime to);

    Payment save(Payment payment);

    void flush();
}
