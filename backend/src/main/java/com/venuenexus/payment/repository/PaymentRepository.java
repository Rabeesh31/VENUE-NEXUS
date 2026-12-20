package com.venuenexus.payment.repository;

import com.venuenexus.common.repository.TenantScopedRepository;
import com.venuenexus.payment.entity.Payment;
import com.venuenexus.payment.entity.PaymentProviderType;
import com.venuenexus.payment.entity.PaymentStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.stereotype.Repository;
import jakarta.persistence.LockModeType;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Tenant-scoped repository for {@link Payment} records.
 */
@Repository
public interface PaymentRepository extends TenantScopedRepository<Payment, UUID> {

    Optional<Payment> findByTenantIdAndSessionIdAndIdempotencyKey(UUID tenantId, UUID sessionId, String idempotencyKey);

    Optional<Payment> findByTenantIdAndSessionIdAndStatusIn(UUID tenantId, UUID sessionId, Collection<PaymentStatus> statuses);

    Optional<Payment> findByTenantIdAndProviderOrderId(UUID tenantId, String providerOrderId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT p FROM Payment p
        WHERE p.tenantId = :tenantId
          AND p.venueId = :venueId
          AND p.id = :paymentId
        """)
    Optional<Payment> findByTenantIdAndVenueIdAndIdForUpdate(
            @Param("tenantId") UUID tenantId,
            @Param("venueId") UUID venueId,
            @Param("paymentId") UUID paymentId);

    Optional<Payment> findByProviderAndProviderPaymentId(PaymentProviderType provider, String providerPaymentId);

    List<Payment> findByTenantIdAndSessionIdOrderByCreatedAtDesc(UUID tenantId, UUID sessionId);

    Page<Payment> findByTenantIdAndVenueIdOrderByCreatedAtDesc(UUID tenantId, UUID venueId, Pageable pageable);

    Page<Payment> findByTenantIdAndVenueIdAndNeedsReviewTrueOrderByCreatedAtDesc(UUID tenantId, UUID venueId, Pageable pageable);

    List<Payment> findByTenantIdAndStatusAndCheckoutStartedAtBefore(UUID tenantId, PaymentStatus status, OffsetDateTime cutoff);

    @Query("""
        SELECT COALESCE(SUM(p.amountPaise), 0) FROM Payment p
        WHERE p.tenantId = :tenantId
          AND p.sessionId = :sessionId
          AND p.status = com.venuenexus.payment.entity.PaymentStatus.PAID
        """)
    long sumPaidPaiseByTenantIdAndSessionId(@Param("tenantId") UUID tenantId, @Param("sessionId") UUID sessionId);
}
