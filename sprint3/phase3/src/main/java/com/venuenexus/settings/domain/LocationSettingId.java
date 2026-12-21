package com.venuenexus.settings.domain;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

/**
 * Composite key for {@code location_setting (tenant_id, location_id)}.
 */
public class LocationSettingId implements Serializable {

    private UUID tenantId;
    private UUID locationId;

    protected LocationSettingId() {
    }

    public LocationSettingId(UUID tenantId, UUID locationId) {
        this.tenantId = tenantId;
        this.locationId = locationId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof LocationSettingId that)) return false;
        return Objects.equals(tenantId, that.tenantId) && Objects.equals(locationId, that.locationId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(tenantId, locationId);
    }
}
