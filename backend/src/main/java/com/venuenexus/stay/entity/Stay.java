package com.venuenexus.stay.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "stay")
public class Stay {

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
    @Column(name = "resource_id", nullable = false, updatable = false)
    private UUID resourceId;

    @NotBlank
    @Size(max = 80)
    @Column(name = "guest_name", nullable = false, length = 80)
    private String guestName;

    @Size(max = 40)
    @Column(name = "booking_ref", length = 40)
    private String bookingRef;

    @NotBlank
    @Size(min = 64, max = 64)
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "stay_code_hash", nullable = false, length = 64, columnDefinition = "char(64)")
    private String stayCodeHash;

    @NotNull
    @Column(name = "check_in_at", nullable = false)
    private OffsetDateTime checkInAt;

    @NotNull
    @Column(name = "check_out_at", nullable = false)
    private OffsetDateTime checkOutAt;

    @Builder.Default
    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 12)
    private StayStatus status = StayStatus.ACTIVE;

    @Builder.Default
    @Min(0)
    @Column(name = "failed_attempts", nullable = false)
    private int failedAttempts = 0;

    @Column(name = "locked_until")
    private OffsetDateTime lockedUntil;

    @NotNull
    @Column(name = "created_by", nullable = false, updatable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "ended_at")
    private OffsetDateTime endedAt;

    @PrePersist
    protected void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = OffsetDateTime.now(ZoneOffset.UTC);
        }
    }
}
