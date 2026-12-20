package com.venuenexus.settings.repository;

import com.venuenexus.common.repository.TenantScopedRepository;
import com.venuenexus.settings.entity.LocationSetting;
import com.venuenexus.settings.entity.LocationSettingId;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/**
 * Tenant-scoped repository for {@link LocationSetting}.
 */
@Repository
public interface LocationSettingRepository extends TenantScopedRepository<LocationSetting, LocationSettingId> {

    Optional<LocationSetting> findByTenantIdAndIdLocationId(UUID tenantId, UUID locationId);
}
