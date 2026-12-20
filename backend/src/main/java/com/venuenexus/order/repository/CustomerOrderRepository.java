package com.venuenexus.order.repository;

import com.venuenexus.common.repository.TenantScopedRepository;
import com.venuenexus.order.entity.CustomerOrder;
import com.venuenexus.order.entity.OrderStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Tenant-scoped repository for {@link CustomerOrder} supporting idempotent order lookup
 * and session bill calculation.
 */
@Repository
public interface CustomerOrderRepository extends TenantScopedRepository<CustomerOrder, UUID> {

    Optional<CustomerOrder> findByTenantIdAndSessionIdAndIdempotencyKey(UUID tenantId, UUID sessionId, String idempotencyKey);

    @Query("""
        SELECT DISTINCT o FROM CustomerOrder o
        LEFT JOIN FETCH o.items
        WHERE o.tenantId = :tenantId AND o.sessionId = :sessionId AND o.idempotencyKey = :idempotencyKey
        """)
    Optional<CustomerOrder> findDetailedByTenantIdAndSessionIdAndIdempotencyKey(@Param("tenantId") UUID tenantId,
                                                                                @Param("sessionId") UUID sessionId,
                                                                                @Param("idempotencyKey") String idempotencyKey);

    List<CustomerOrder> findByTenantIdAndSessionIdOrderByPlacedAtDesc(UUID tenantId, UUID sessionId);

    Page<CustomerOrder> findByTenantIdAndVenueIdOrderByPlacedAtDesc(UUID tenantId, UUID venueId, Pageable pageable);

    Page<CustomerOrder> findByTenantIdAndVenueIdAndStatusOrderByPlacedAtDesc(UUID tenantId, UUID venueId, OrderStatus status, Pageable pageable);

    @Query("""
        SELECT COALESCE(SUM(o.totalPaise), 0) FROM CustomerOrder o
        WHERE o.tenantId = :tenantId
          AND o.sessionId = :sessionId
          AND o.status <> com.venuenexus.order.entity.OrderStatus.CANCELLED
        """)
    long sumNonCancelledTotalPaiseByTenantIdAndSessionId(@Param("tenantId") UUID tenantId,
                                                         @Param("sessionId") UUID sessionId);

    @Query("""
        SELECT COALESCE(SUM(o.totalPaise), 0) FROM CustomerOrder o
        WHERE o.tenantId = :tenantId
          AND o.sessionId = :sessionId
          AND o.status NOT IN (
              com.venuenexus.order.entity.OrderStatus.CANCELLED,
              com.venuenexus.order.entity.OrderStatus.REJECTED
          )
        """)
    long sumBillableTotalPaiseByTenantIdAndSessionId(@Param("tenantId") UUID tenantId,
                                                     @Param("sessionId") UUID sessionId);

    List<CustomerOrder> findByTenantIdAndSessionIdOrderByPlacedAtAsc(UUID tenantId, UUID sessionId);
}
