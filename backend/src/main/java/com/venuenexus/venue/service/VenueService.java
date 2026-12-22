package com.venuenexus.venue.service;

import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.venue.entity.Department;
import com.venuenexus.venue.repository.DepartmentRepository;
import com.venuenexus.venue.repository.LocationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Minimal venue ownership adapter consumed by the catalogue module.
 */
@Service
public class VenueService {

    private final LocationRepository locations;
    private final DepartmentRepository departments;

    public VenueService(LocationRepository locations, DepartmentRepository departments) {
        this.locations = locations;
        this.departments = departments;
    }

    @Transactional(readOnly = true)
    public void requireVenueOwnedByTenant(UUID tenantId, UUID venueId) {
        if (locations.findByTenantIdAndId(tenantId, venueId).isEmpty()) {
            throw new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Venue not found.");
        }
    }

    @Transactional(readOnly = true)
    public void requireDepartmentOwnedByVenue(UUID tenantId, UUID venueId, UUID departmentId) {
        Department department = departments.findByTenantIdAndId(tenantId, departmentId)
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Department not found."));
        if (!venueId.equals(department.getLocationId())) {
            throw new ApiException(ErrorCode.INVALID_PARENT_CHILD, "Department does not belong to the requested venue.");
        }
    }
}
