package com.venuenexus.request.repository;

import com.venuenexus.common.repository.TenantScopedRepository;
import com.venuenexus.request.entity.StayCharge;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface StayChargeRepository extends TenantScopedRepository<StayCharge, UUID> {

    List<StayCharge> findByTenantIdAndStayIdOrderByCreatedAtAsc(UUID tenantId, UUID stayId);
}
