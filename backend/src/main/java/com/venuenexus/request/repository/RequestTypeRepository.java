package com.venuenexus.request.repository;

import com.venuenexus.common.repository.TenantScopedRepository;
import com.venuenexus.request.entity.RequestType;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface RequestTypeRepository extends TenantScopedRepository<RequestType, UUID> {

    List<RequestType> findByTenantIdAndVenueIdAndActiveTrueOrderBySortOrderAsc(UUID tenantId, UUID venueId);

    Optional<RequestType> findByTenantIdAndVenueIdAndCode(UUID tenantId, UUID venueId, String code);
}
