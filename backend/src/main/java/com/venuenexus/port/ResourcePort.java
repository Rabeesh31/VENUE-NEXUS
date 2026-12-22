package com.venuenexus.port;

import java.util.Optional;
import java.util.UUID;

/**
 * Port for querying physical resources (tables, rooms, etc.) owned by a tenant.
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
            String venueName,
            String name,
            ResourceStatus status
    ) {
        public ResourceInfo(
                UUID resourceId,
                UUID tenantId,
                UUID venueId,
                String name,
                ResourceStatus status
        ) {
            this(resourceId, tenantId, venueId, "", name, status);
        }
    }
}
