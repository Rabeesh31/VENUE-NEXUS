package com.venuenexus.resource.adapter;

import com.venuenexus.port.ResourcePort;
import com.venuenexus.resource.domain.Resource;
import com.venuenexus.resource.repo.ResourceRepository;
import com.venuenexus.venue.entity.Location;
import com.venuenexus.venue.repository.LocationRepository;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Tenant-scoped {@link ResourcePort} backed by Phase 2 {@link ResourceRepository} and {@link LocationRepository}.
 * Maps V3 resource statuses {@code MAINTENANCE} and {@code DISABLED} to {@link ResourceStatus#OUT_OF_SERVICE}.
 */
@Component
public class JpaResourcePortAdapter implements ResourcePort {

    private final ResourceRepository resources;
    private final LocationRepository locations;

    public JpaResourcePortAdapter(ResourceRepository resources, LocationRepository locations) {
        this.resources = Objects.requireNonNull(resources);
        this.locations = Objects.requireNonNull(locations);
    }

    @Override
    public Optional<ResourceInfo> find(UUID tenantId, UUID resourceId) {
        if (tenantId == null || resourceId == null) {
            return Optional.empty();
        }
        return resources.findByIdAndTenantId(resourceId, tenantId)
                .map(r -> {
                    String venueName = locations.findByTenantIdAndId(r.getTenantId(), r.getLocationId())
                            .map(Location::getName)
                            .orElse("");
                    return toInfo(r, venueName);
                });
    }

    private static ResourceInfo toInfo(Resource r, String venueName) {
        com.venuenexus.port.ResourcePort.ResourceStatus mapped = switch (r.getStatus()) {
            case OCCUPIED, RESERVED -> com.venuenexus.port.ResourcePort.ResourceStatus.OCCUPIED;
            case MAINTENANCE, DISABLED -> com.venuenexus.port.ResourcePort.ResourceStatus.OUT_OF_SERVICE;
            case AVAILABLE -> com.venuenexus.port.ResourcePort.ResourceStatus.AVAILABLE;
        };
        return new ResourceInfo(r.getId(), r.getTenantId(), r.getLocationId(), venueName, r.getDisplayName(), mapped);
    }
}
