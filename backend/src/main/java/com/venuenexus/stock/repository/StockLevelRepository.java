package com.venuenexus.stock.repository;

import com.venuenexus.common.repository.TenantScopedRepository;
import com.venuenexus.stock.entity.StockLevel;
import com.venuenexus.stock.entity.StockLevelId;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Tenant-scoped repository for {@link StockLevel} inventory tracking.
 */
@Repository
public interface StockLevelRepository extends TenantScopedRepository<StockLevel, StockLevelId> {

    Optional<StockLevel> findByTenantIdAndIdMenuItemId(UUID tenantId, UUID menuItemId);

    List<StockLevel> findByTenantIdAndIdMenuItemIdIn(UUID tenantId, Collection<UUID> menuItemIds);

    @Modifying
    @Query("""
        UPDATE StockLevel s
        SET s.quantity = s.quantity - :delta, s.updatedAt = CURRENT_TIMESTAMP
        WHERE s.id.tenantId = :tenantId
          AND s.id.menuItemId = :menuItemId
          AND s.quantity >= :delta
        """)
    int decrementIfAvailable(@Param("tenantId") UUID tenantId,
                             @Param("menuItemId") UUID menuItemId,
                             @Param("delta") int delta);

    @Modifying
    @Query("""
        UPDATE StockLevel s
        SET s.quantity = s.quantity + :delta, s.updatedAt = CURRENT_TIMESTAMP
        WHERE s.id.tenantId = :tenantId
          AND s.id.menuItemId = :menuItemId
        """)
    int incrementStock(@Param("tenantId") UUID tenantId,
                       @Param("menuItemId") UUID menuItemId,
                       @Param("delta") int delta);
}
