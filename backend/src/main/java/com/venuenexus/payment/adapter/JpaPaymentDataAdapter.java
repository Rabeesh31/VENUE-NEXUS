package com.venuenexus.payment.adapter;

import com.venuenexus.payment.entity.Payment;
import com.venuenexus.payment.entity.PaymentProviderType;
import com.venuenexus.payment.entity.PaymentStatus;
import com.venuenexus.payment.port.PaymentDataPort;
import com.venuenexus.payment.repository.PaymentRepository;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class JpaPaymentDataAdapter implements PaymentDataPort {

    private final PaymentRepository repository;

    public JpaPaymentDataAdapter(PaymentRepository repository) {
        this.repository = repository;
    }

    @Override
    public Optional<Payment> findByTenantIdAndId(UUID tenantId, UUID paymentId) {
        return repository.findByTenantIdAndId(tenantId, paymentId);
    }

    @Override
    public Optional<Payment> lockByTenantIdAndId(UUID tenantId, UUID paymentId) {
        return repository.lockByTenantIdAndId(tenantId, paymentId);
    }

    @Override
    public Optional<Payment> findByProviderAndProviderPaymentId(
            PaymentProviderType provider, String providerPaymentId) {
        return repository.findByProviderAndProviderPaymentId(provider, providerPaymentId);
    }

    @Override
    public Optional<Payment> findByTenantIdAndProviderOrderId(UUID tenantId, String providerOrderId) {
        return repository.findByTenantIdAndProviderOrderId(tenantId, providerOrderId);
    }

    @Override
    public List<Payment> findByTenantIdAndStatusAndPaidAtBetweenOrderByPaidAtAsc(
            UUID tenantId, PaymentStatus status, OffsetDateTime from, OffsetDateTime to) {
        return repository.findByTenantIdAndStatusAndPaidAtBetweenOrderByPaidAtAsc(tenantId, status, from, to);
    }

    @Override
    public Payment save(Payment payment) {
        return repository.save(payment);
    }

    @Override
    public void flush() {
        repository.flush();
    }
}
