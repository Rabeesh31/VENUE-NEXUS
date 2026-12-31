package com.venuenexus.settings.repository;

import com.venuenexus.common.repository.TenantScopedRepository;
import com.venuenexus.settings.entity.FeatureFlag;
import com.venuenexus.settings.entity.FeatureFlagId;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Tenant-scoped repository for {@link FeatureFlag}.
 */
@Repository
public interface FeatureFlagRepository extends TenantScopedRepository<FeatureFlag, FeatureFlagId> {

    List<FeatureFlag> findByTenantIdAndIdLocationId(UUID tenantId, UUID locationId);

    Optional<FeatureFlag> findByTenantIdAndIdLocationIdAndIdFlag(UUID tenantId, UUID locationId, String flag);
}
