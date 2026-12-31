package com.venuenexus.payment.adapter;

import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.payment.entity.Payment;
import com.venuenexus.payment.entity.PaymentStatus;
import com.venuenexus.payment.repository.PaymentRepository;
import com.venuenexus.port.PaymentStatusQueryPort;
import com.venuenexus.security.context.ScopeContext;
import com.venuenexus.security.context.TenantContext;
import com.venuenexus.session.service.CustomerSessionContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Payment-module adapter implementing {@link PaymentStatusQueryPort} with strict tenant scoping
 * and fail-closed provider handling during Stage B1.
 */
@Component
public class PaymentStatusQueryAdapter implements PaymentStatusQueryPort {

    private static final Logger log = LoggerFactory.getLogger(PaymentStatusQueryAdapter.class);

    /**
     * Optional Stage D hook allowing payment provider lookup without changing this Stage B1 adapter.
     */
    @FunctionalInterface
    public interface ProcessingPaymentProbe {
        BeforeCloseResolution resolve(Payment processingPayment);
    }

    private final PaymentRepository paymentRepository;
    private final ProcessingPaymentProbe processingProbe;

    public PaymentStatusQueryAdapter(PaymentRepository paymentRepository) {
        this(paymentRepository, (ProcessingPaymentProbe) null);
    }

    public PaymentStatusQueryAdapter(PaymentRepository paymentRepository, ProcessingPaymentProbe processingProbe) {
        this.paymentRepository = Objects.requireNonNull(paymentRepository, "paymentRepository must not be null");
        this.processingProbe = processingProbe;
    }

    @Autowired
    public PaymentStatusQueryAdapter(
            PaymentRepository paymentRepository,
            ObjectProvider<ProcessingPaymentProbe> processingProbeProvider
    ) {
        this(
                paymentRepository,
                processingProbeProvider != null ? processingProbeProvider.getIfAvailable() : null
        );
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasProcessingPayment(UUID sessionId) {
        Objects.requireNonNull(sessionId, "sessionId must not be null");

        Optional<UUID> staffTenant = TenantContext.currentTenantId();
        Optional<CustomerSessionContext.CustomerSessionPrincipal> customerPrincipal = CustomerSessionContext.get();

        if (staffTenant.isPresent() && customerPrincipal.isPresent()) {
            UUID customerTenant = customerPrincipal.get().tenantId();
            if (customerTenant == null || !staffTenant.get().equals(customerTenant)) {
                throw new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Resource not found");
            }
            return paymentRepository.existsByTenantIdAndSessionIdAndStatus(
                    staffTenant.get(), sessionId, PaymentStatus.PROCESSING);
        }

        if (staffTenant.isPresent()) {
            return paymentRepository.existsByTenantIdAndSessionIdAndStatus(
                    staffTenant.get(), sessionId, PaymentStatus.PROCESSING);
        }

        if (customerPrincipal.isPresent()) {
            UUID customerTenant = customerPrincipal.get().tenantId();
            if (customerTenant == null) {
                throw new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Resource not found");
            }
            return paymentRepository.existsByTenantIdAndSessionIdAndStatus(
                    customerTenant, sessionId, PaymentStatus.PROCESSING);
        }

        if (ScopeContext.current().map(ScopeContext::isPlatformScoped).orElse(false)) {
            throw new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Resource not found");
        }

        return paymentRepository.existsForOwningSessionByStatus(sessionId, PaymentStatus.PROCESSING);
    }

    @Override
    @Transactional
    public BeforeCloseResolution resolveBeforeClose(UUID tenantId, UUID sessionId) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(sessionId, "sessionId must not be null");
        assertTenantContextMatches(tenantId);

        List<Payment> processingPayments = paymentRepository
                .findByTenantIdAndSessionIdAndStatusOrderByCreatedAtDesc(
                        tenantId, sessionId, PaymentStatus.PROCESSING);

        if (processingPayments.isEmpty()) {
            return BeforeCloseResolution.NOT_CAPTURED;
        }

        if (processingProbe == null) {
            return BeforeCloseResolution.UNKNOWN;
        }

        for (Payment processing : processingPayments) {
            try {
                BeforeCloseResolution resolution = processingProbe.resolve(processing);
                if (resolution == null || resolution == BeforeCloseResolution.UNKNOWN) {
                    return BeforeCloseResolution.UNKNOWN;
                }
                if (resolution == BeforeCloseResolution.CAPTURED) {
                    return BeforeCloseResolution.CAPTURED;
                }
            } catch (RuntimeException ex) {
                log.warn("Pre-close provider lookup failed safely [tenantId={}, sessionId={}, paymentId={}]: {}",
                        tenantId, sessionId, processing.getId(), ex.getClass().getSimpleName());
                return BeforeCloseResolution.UNKNOWN;
            }
        }

        return BeforeCloseResolution.NOT_CAPTURED;
    }

    private static void assertTenantContextMatches(UUID tenantId) {
        Optional<UUID> staffTenant = TenantContext.currentTenantId();
        if (staffTenant.isPresent() && !staffTenant.get().equals(tenantId)) {
            throw new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Resource not found");
        }
        Optional<CustomerSessionContext.CustomerSessionPrincipal> customerPrincipal = CustomerSessionContext.get();
        if (customerPrincipal.isPresent() && !tenantId.equals(customerPrincipal.get().tenantId())) {
            throw new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Resource not found");
        }
        if (staffTenant.isEmpty()
                && customerPrincipal.isEmpty()
                && ScopeContext.current().map(ScopeContext::isPlatformScoped).orElse(false)) {
            throw new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Resource not found");
        }
    }
}
