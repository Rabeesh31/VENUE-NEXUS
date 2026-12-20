package com.venuenexus.settings.domain;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

/**
 * Composite primary key for {@code feature_flag (tenant_id, location_id, flag)}.
 */
public class FeatureFlagId implements Serializable {

    private UUID tenantId;
    private UUID locationId;
    private String flag;

    protected FeatureFlagId() {
    }

    public FeatureFlagId(UUID tenantId, UUID locationId, String flag) {
        this.tenantId = tenantId;
        this.locationId = locationId;
        this.flag = flag;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof FeatureFlagId that)) return false;
        return Objects.equals(tenantId, that.tenantId)
                && Objects.equals(locationId, that.locationId)
                && Objects.equals(flag, that.flag);
    }

    @Override
    public int hashCode() {
        return Objects.hash(tenantId, locationId, flag);
    }
}
