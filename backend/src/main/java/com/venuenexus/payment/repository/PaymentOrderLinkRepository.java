package com.venuenexus.payment.repository;

import com.venuenexus.common.repository.TenantScopedRepository;
import com.venuenexus.payment.entity.PaymentOrderLink;
import com.venuenexus.payment.entity.PaymentOrderLinkId;
import com.venuenexus.payment.entity.PaymentStatus;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

/**
 * Tenant-scoped repository for {@link PaymentOrderLink} order-to-payment allocations.
 */
@Repository
public interface PaymentOrderLinkRepository extends TenantScopedRepository<PaymentOrderLink, PaymentOrderLinkId> {

    List<PaymentOrderLink> findByTenantIdAndIdPaymentId(UUID tenantId, UUID paymentId);

    List<PaymentOrderLink> findByTenantIdAndIdOrderId(UUID tenantId, UUID orderId);

    @Query("""
        SELECT CASE WHEN COUNT(l) > 0 THEN true ELSE false END
        FROM PaymentOrderLink l
        JOIN l.payment p
        WHERE l.tenantId = :tenantId AND l.id.orderId = :orderId AND p.status = :status
        """)
    boolean existsByTenantIdAndOrderIdAndPaymentStatus(@Param("tenantId") UUID tenantId,
                                                       @Param("orderId") UUID orderId,
                                                       @Param("status") PaymentStatus status);
}
