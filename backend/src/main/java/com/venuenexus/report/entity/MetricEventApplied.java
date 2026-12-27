package com.venuenexus.report.entity;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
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
@Table(name = "metric_event_applied")
public class MetricEventApplied {

    @NotNull
    @EmbeddedId
    private MetricEventAppliedId id;

    @Column(name = "tenant_id", insertable = false, updatable = false)
    private UUID tenantId;

    @NotBlank
    @Size(max = 60)
    @Column(name = "event_type", nullable = false, length = 60)
    private String eventType;

    @Column(name = "applied_at", nullable = false, updatable = false)
    private OffsetDateTime appliedAt;

    @PrePersist
    protected void onCreate() {
        if (this.appliedAt == null) {
            this.appliedAt = OffsetDateTime.now(ZoneOffset.UTC);
        }
    }
}
