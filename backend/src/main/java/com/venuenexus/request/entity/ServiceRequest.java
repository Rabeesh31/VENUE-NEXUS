package com.venuenexus.request.entity;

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
import jakarta.persistence.Version;
import jakarta.validation.constraints.Min;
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
    name = "service_request",
    uniqueConstraints = {
        @UniqueConstraint(name = "uq_service_request_session_idempotency", columnNames = {"session_id", "idempotency_key"})
    }
)
public class ServiceRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;

    @NotNull
    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @NotNull
    @Column(name = "venue_id", nullable = false, updatable = false)
    private UUID venueId;

    @NotNull
    @Column(name = "session_id", nullable = false, updatable = false)
    private UUID sessionId;

    @NotNull
    @Column(name = "stay_id", nullable = false, updatable = false)
    private UUID stayId;

    @NotNull
    @Column(name = "resource_id", nullable = false, updatable = false)
    private UUID resourceId;

    @NotNull
    @Column(name = "request_type_id", nullable = false, updatable = false)
    private UUID requestTypeId;

    @Size(max = 300)
    @Column(name = "note", length = 300)
    private String note;

    @Builder.Default
    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private RequestStatus status = RequestStatus.NEW;

    @Builder.Default
    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "priority", nullable = false, length = 8)
    private RequestPriority priority = RequestPriority.NORMAL;

    @NotNull
    @Column(name = "due_at", nullable = false)
    private OffsetDateTime dueAt;

    @Column(name = "sla_breached_at")
    private OffsetDateTime slaBreachedAt;

    @Builder.Default
    @Min(0)
    @Column(name = "escalation_level", nullable = false)
    private int escalationLevel = 0;

    @Column(name = "assigned_to")
    private UUID assignedTo;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "status_changed_at", nullable = false)
    private OffsetDateTime statusChangedAt;

    @Column(name = "done_at")
    private OffsetDateTime doneAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @NotBlank
    @Size(max = 64)
    @Column(name = "idempotency_key", nullable = false, updatable = false, length = 64)
    private String idempotencyKey;

    @PrePersist
    protected void onCreate() {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        if (this.createdAt == null) {
            this.createdAt = now;
        }
        if (this.statusChangedAt == null) {
            this.statusChangedAt = now;
        }
    }
}
