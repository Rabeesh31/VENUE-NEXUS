package com.venuenexus.order.repository;

import com.venuenexus.common.repository.TenantScopedRepository;
import com.venuenexus.order.entity.OrderItem;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

/**
 * Tenant-scoped repository for {@link OrderItem} snapshots.
 */
@Repository
public interface OrderItemRepository extends TenantScopedRepository<OrderItem, UUID> {

    List<OrderItem> findByTenantIdAndOrderIdOrderByCreatedAtAsc(UUID tenantId, UUID orderId);
}
