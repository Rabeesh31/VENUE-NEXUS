package com.venuenexus.catalogue.repository;

import com.venuenexus.catalogue.entity.MenuItem;
import com.venuenexus.common.repository.TenantScopedRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Tenant-scoped repository for {@link MenuItem} catalogue queries.
 */
@Repository
public interface MenuItemRepository extends TenantScopedRepository<MenuItem, UUID> {

    Optional<MenuItem> findByTenantIdAndVenueIdAndId(UUID tenantId, UUID venueId, UUID id);

    Optional<MenuItem> findByTenantIdAndVenueIdAndName(UUID tenantId, UUID venueId, String name);

    List<MenuItem> findByTenantIdAndVenueIdOrderBySortOrderAscNameAsc(UUID tenantId, UUID venueId);

    List<MenuItem> findByTenantIdAndVenueIdAndAvailableTrueOrderByCategoryAscSortOrderAscNameAsc(UUID tenantId, UUID venueId);

    Page<MenuItem> findByTenantIdAndVenueId(UUID tenantId, UUID venueId, Pageable pageable);

    Page<MenuItem> findByTenantIdAndVenueIdAndCategoryIgnoreCase(UUID tenantId, UUID venueId, String category, Pageable pageable);

    List<MenuItem> findByTenantIdAndVenueIdAndDepartmentIgnoreCaseOrderBySortOrderAscNameAsc(UUID tenantId, UUID venueId, String department);

    List<MenuItem> findByTenantIdAndVenueIdAndIdIn(UUID tenantId, UUID venueId, Collection<UUID> ids);

    @Query("""
        SELECT m FROM MenuItem m
        WHERE m.tenantId = :tenantId
          AND m.venueId = :venueId
          AND (LOWER(m.name) LIKE LOWER(CONCAT('%', :query, '%'))
               OR LOWER(COALESCE(m.description, '')) LIKE LOWER(CONCAT('%', :query, '%')))
        ORDER BY m.sortOrder ASC, m.name ASC
        """)
    List<MenuItem> searchByTenantIdAndVenueId(@Param("tenantId") UUID tenantId,
                                              @Param("venueId") UUID venueId,
                                              @Param("query") String query);
}
