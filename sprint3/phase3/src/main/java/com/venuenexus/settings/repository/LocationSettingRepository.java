package com.venuenexus.settings.repository;

import com.venuenexus.settings.domain.LocationSetting;
import com.venuenexus.settings.domain.LocationSettingId;
import org.springframework.data.repository.Repository;

import java.util.Optional;
import java.util.UUID;

public interface LocationSettingRepository extends Repository<LocationSetting, LocationSettingId> {

    LocationSetting save(LocationSetting entity);

    Optional<LocationSetting> findByTenantIdAndLocationId(UUID tenantId, UUID locationId);
}
