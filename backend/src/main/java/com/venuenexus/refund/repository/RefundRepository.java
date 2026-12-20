package com.venuenexus.refund.repository;

import com.venuenexus.common.repository.TenantScopedRepository;
import com.venuenexus.refund.entity.Refund;
import com.venuenexus.refund.entity.RefundStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Tenant-scoped repository for {@link Refund} requests and workflow state.
 */
@Repository
public interface RefundRepository extends TenantScopedRepository<Refund, UUID> {

    Optional<Refund> findByTenantIdAndIdempotencyKey(UUID tenantId, String idempotencyKey);

    @Query("""
        SELECT COALESCE(SUM(r.amountPaise), 0) FROM Refund r
        WHERE r.tenantId = :tenantId
          AND r.paymentId = :paymentId
          AND r.status IN (
              com.venuenexus.refund.entity.RefundStatus.REQUESTED,
              com.venuenexus.refund.entity.RefundStatus.APPROVED,
              com.venuenexus.refund.entity.RefundStatus.PROCESSING,
              com.venuenexus.refund.entity.RefundStatus.COMPLETED
          )
        """)
    long sumReservedRefundPaiseByTenantIdAndPaymentId(@Param("tenantId") UUID tenantId, @Param("paymentId") UUID paymentId);

    List<Refund> findByTenantIdAndPaymentIdOrderByRequestedAtDesc(UUID tenantId, UUID paymentId);

    Page<Refund> findByTenantIdAndVenueIdAndStatusOrderByRequestedAtAsc(
            UUID tenantId, UUID venueId, RefundStatus status, Pageable pageable);

    List<Refund> findByTenantIdAndStatusOrderByRequestedAtAsc(UUID tenantId, RefundStatus status);

}
