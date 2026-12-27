package com.venuenexus.request.entity;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "staff_availability")
public class StaffAvailability {

    @NotNull
    @EmbeddedId
    private StaffAvailabilityId id;

    @Column(name = "tenant_id", insertable = false, updatable = false)
    private UUID tenantId;

    @Builder.Default
    @Column(name = "on_duty", nullable = false)
    private boolean onDuty = false;

    @Column(name = "changed_at", nullable = false)
    private OffsetDateTime changedAt;

    @PrePersist
    protected void onCreate() {
        if (this.changedAt == null) {
            this.changedAt = OffsetDateTime.now(ZoneOffset.UTC);
        }
    }
}
