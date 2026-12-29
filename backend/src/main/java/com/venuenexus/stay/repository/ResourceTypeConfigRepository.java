package com.venuenexus.stay.repository;

import com.venuenexus.common.repository.TenantScopedRepository;
import com.venuenexus.stay.entity.ResourceTypeConfig;
import com.venuenexus.stay.entity.ResourceTypeConfigId;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface ResourceTypeConfigRepository extends TenantScopedRepository<ResourceTypeConfig, ResourceTypeConfigId> {

    List<ResourceTypeConfig> findByTenantIdAndEnabledTrue(UUID tenantId);
}
