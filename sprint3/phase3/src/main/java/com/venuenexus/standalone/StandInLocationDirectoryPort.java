package com.venuenexus.standalone;

import com.venuenexus.port.LocationDirectoryPort;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Stand-in {@link LocationDirectoryPort} for standalone unit/slice tests.
 */
public class StandInLocationDirectoryPort implements LocationDirectoryPort {

    @Override
    public Optional<LocationInfo> findByTenantAndId(UUID tenantId, UUID locationId) {
        return Optional.empty();
    }

    @Override
    public Optional<LocationInfo> findById(UUID locationId) {
        return Optional.empty();
    }

    @Override
    public List<LocationInfo> listByTenant(UUID tenantId) {
        return List.of();
    }

    @Override
    public List<LocationInfo> listAll() {
        return List.of();
    }
}
