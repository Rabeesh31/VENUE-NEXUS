package com.venuenexus.automation.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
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
@Table(
    name = "automation_run",
    uniqueConstraints = {
        @UniqueConstraint(name = "uq_automation_run_rule_event", columnNames = {"rule_id", "source_event_id"})
    }
)
public class AutomationRun {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;

    @NotNull
    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @NotNull
    @Column(name = "rule_id", nullable = false, updatable = false)
    private UUID ruleId;

    @NotBlank
    @Size(max = 80)
    @Column(name = "source_event_id", nullable = false, updatable = false, length = 80)
    private String sourceEventId;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "outcome", nullable = false, length = 12)
    private AutomationOutcome outcome;

    @Size(max = 200)
    @Column(name = "detail", length = 200)
    private String detail;

    @Column(name = "ran_at", nullable = false, updatable = false)
    private OffsetDateTime ranAt;

    @PrePersist
    protected void onCreate() {
        if (this.ranAt == null) {
            this.ranAt = OffsetDateTime.now(ZoneOffset.UTC);
        }
    }
}
