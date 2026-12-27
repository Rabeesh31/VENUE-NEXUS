package com.venuenexus.request.repository;

import com.venuenexus.common.repository.TenantScopedRepository;
import com.venuenexus.request.entity.StaffAvailability;
import com.venuenexus.request.entity.StaffAvailabilityId;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface StaffAvailabilityRepository extends TenantScopedRepository<StaffAvailability, StaffAvailabilityId> {

    List<StaffAvailability> findByTenantIdAndOnDutyTrue(UUID tenantId);
}
