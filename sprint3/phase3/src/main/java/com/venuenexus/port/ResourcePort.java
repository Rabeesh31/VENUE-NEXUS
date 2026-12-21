package com.venuenexus.port;

import java.util.Optional;
import java.util.UUID;

/**
 * Port for querying physical resources (tables, rooms, etc.) owned by a tenant.
 * Replaced by Phase 4 resource module on merge.
 */
public interface ResourcePort {

    Optional<ResourceInfo> find(UUID tenantId, UUID resourceId);

    enum ResourceStatus {
        AVAILABLE,
        OCCUPIED,
        OUT_OF_SERVICE
    }

    record ResourceInfo(
            UUID resourceId,
            UUID tenantId,
            UUID venueId,
            String name,
            ResourceStatus status
    ) {
    }
}
