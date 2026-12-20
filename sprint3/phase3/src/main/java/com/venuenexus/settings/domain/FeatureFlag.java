package com.venuenexus.settings.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Entity mapped to V015 {@code feature_flag}.
 */
@Entity
@Table(name = "feature_flag")
@IdClass(FeatureFlagId.class)
public class FeatureFlag {

    @Id
    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Id
    @Column(name = "location_id", nullable = false)
    private UUID locationId;

    @Id
    @Column(name = "flag", nullable = false, length = 40)
    private String flag;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    @Column(name = "changed_by")
    private UUID changedBy;

    @Column(name = "changed_at", nullable = false)
    private Instant changedAt;

    protected FeatureFlag() {
    }

    public FeatureFlag(UUID tenantId, UUID locationId, String flag, boolean enabled, UUID changedBy, Instant changedAt) {
        this.tenantId = Objects.requireNonNull(tenantId);
        this.locationId = Objects.requireNonNull(locationId);
        this.flag = Objects.requireNonNull(flag);
        this.enabled = enabled;
        this.changedBy = changedBy;
        this.changedAt = Objects.requireNonNull(changedAt);
    }

    public void update(boolean enabled, UUID changedBy, Instant changedAt) {
        this.enabled = enabled;
        this.changedBy = changedBy;
        this.changedAt = Objects.requireNonNull(changedAt);
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public UUID getLocationId() {
        return locationId;
    }

    public String getFlag() {
        return flag;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public UUID getChangedBy() {
        return changedBy;
    }

    public Instant getChangedAt() {
        return changedAt;
    }
}
