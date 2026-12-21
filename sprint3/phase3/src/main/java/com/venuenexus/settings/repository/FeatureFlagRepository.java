package com.venuenexus.settings.repository;

import com.venuenexus.settings.domain.FeatureFlag;
import com.venuenexus.settings.domain.FeatureFlagId;
import org.springframework.data.repository.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface FeatureFlagRepository extends Repository<FeatureFlag, FeatureFlagId> {

    FeatureFlag save(FeatureFlag entity);

    List<FeatureFlag> findByTenantIdAndLocationId(UUID tenantId, UUID locationId);

    Optional<FeatureFlag> findByTenantIdAndLocationIdAndFlag(UUID tenantId, UUID locationId, String flag);
}
