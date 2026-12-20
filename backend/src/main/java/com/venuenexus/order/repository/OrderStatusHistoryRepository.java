package com.venuenexus.order.repository;

import com.venuenexus.common.repository.TenantScopedRepository;
import com.venuenexus.order.entity.OrderStatusHistory;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

/**
 * Tenant-scoped repository for append-only {@link OrderStatusHistory} records.
 */
@Repository
public interface OrderStatusHistoryRepository extends TenantScopedRepository<OrderStatusHistory, UUID> {

    List<OrderStatusHistory> findByTenantIdAndOrderIdOrderByCreatedAtAsc(UUID tenantId, UUID orderId);
}
