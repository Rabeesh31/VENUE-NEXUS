package com.venuenexus.catalogue.repository;

import com.venuenexus.catalogue.entity.MenuItem;
import com.venuenexus.common.repository.TenantScopedRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface MenuItemRepository extends TenantScopedRepository<MenuItem, UUID> {

    Optional<MenuItem> findByTenantIdAndVenueIdAndId(UUID tenantId, UUID venueId, UUID id);

    Optional<MenuItem> findByTenantIdAndVenueIdAndNameIgnoreCase(UUID tenantId, UUID venueId, String name);

    Page<MenuItem> findByTenantIdAndVenueId(UUID tenantId, UUID venueId, Pageable pageable);
}
