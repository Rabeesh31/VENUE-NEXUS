package com.venuenexus.venue.repository;

import com.venuenexus.common.repository.TenantScopedRepository;
import com.venuenexus.venue.entity.Location;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/**
 * Tenant-scoped repository for Location entities.
 */
@Repository
public interface LocationRepository extends TenantScopedRepository<Location, UUID> {

    Optional<Location> findByTenantIdAndOrganisationIdAndName(UUID tenantId, UUID organisationId, String name);

    Page<Location> findByTenantIdAndOrganisationId(UUID tenantId, UUID organisationId, Pageable pageable);

    @Query("""
        SELECT l FROM Location l
        WHERE l.tenantId = :tenantId
          AND (:organisationId IS NULL OR l.organisationId = :organisationId)
          AND (:locationId IS NULL OR l.id = :locationId)
        """)
    Page<Location> searchLocations(
            @Param("tenantId") UUID tenantId,
            @Param("organisationId") UUID organisationId,
            @Param("locationId") UUID locationId,
            Pageable pageable);

    @Query("SELECT l.id FROM Location l WHERE l.tenantId = :tenantId AND l.organisationId = :organisationId")
    java.util.List<UUID> findIdsByTenantIdAndOrganisationId(
            @Param("tenantId") UUID tenantId,
            @Param("organisationId") UUID organisationId);
}
