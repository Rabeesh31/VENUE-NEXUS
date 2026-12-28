package com.venuenexus.cart.repository;

import com.venuenexus.cart.entity.CartItem;
import com.venuenexus.common.repository.TenantScopedRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Tenant-scoped repository for {@link CartItem}.
 */
@Repository
public interface CartItemRepository extends TenantScopedRepository<CartItem, UUID> {

    List<CartItem> findByTenantIdAndCartIdOrderByCreatedAtAsc(UUID tenantId, UUID cartId);

    Optional<CartItem> findByTenantIdAndCartIdAndMenuItemId(UUID tenantId, UUID cartId, UUID menuItemId);

    void deleteByTenantIdAndCartId(UUID tenantId, UUID cartId);
}
