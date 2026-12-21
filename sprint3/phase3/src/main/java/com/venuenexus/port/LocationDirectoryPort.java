package com.venuenexus.port;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Port for resolving venue/location metadata (ownership, timezone) across modules.
 */
public interface LocationDirectoryPort {

    Optional<LocationInfo> findByTenantAndId(UUID tenantId, UUID locationId);

    Optional<LocationInfo> findById(UUID locationId);

    List<LocationInfo> listByTenant(UUID tenantId);

    List<LocationInfo> listAll();

    record LocationInfo(
            UUID locationId,
            UUID tenantId,
            String name,
            String timezone
    ) {
    }
}
