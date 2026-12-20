package com.venuenexus.ops.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.venuenexus.venue.entity.Tenant;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

/**
 * Daily payment reconciliation run comparing local payments with the payment provider.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(
    name = "reconciliation_run",
    uniqueConstraints = {
        @UniqueConstraint(name = "uq_reconciliation_tenant_date", columnNames = {"tenant_id", "run_date"})
    }
)
public class ReconciliationRun {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;

    @NotNull
    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tenant_id", insertable = false, updatable = false)
    private Tenant tenant;

    @NotNull
    @Column(name = "run_date", nullable = false)
    private LocalDate runDate;

    @Builder.Default
    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 12)
    private ReconciliationStatus status = ReconciliationStatus.RUNNING;

    @Min(0)
    @Builder.Default
    @Column(name = "checked_count", nullable = false)
    private int checkedCount = 0;

    @Min(0)
    @Builder.Default
    @Column(name = "mismatch_count", nullable = false)
    private int mismatchCount = 0;

    @Builder.Default
    @NotNull
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "details", nullable = false)
    private String details = "[]";

    @Column(name = "started_at", nullable = false)
    private OffsetDateTime startedAt;

    @Column(name = "finished_at")
    private OffsetDateTime finishedAt;

    @PrePersist
    protected void onCreate() {
        if (this.status == null) {
            this.status = ReconciliationStatus.RUNNING;
        }
        if (this.details == null) {
            this.details = "[]";
        }
        if (this.startedAt == null) {
            this.startedAt = OffsetDateTime.now(ZoneOffset.UTC);
        }
    }
}
