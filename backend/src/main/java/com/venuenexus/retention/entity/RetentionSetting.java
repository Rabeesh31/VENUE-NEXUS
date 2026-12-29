package com.venuenexus.retention.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.validation.constraints.Min;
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
@Table(name = "retention_setting")
public class RetentionSetting {

    @Id
    @NotNull
    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Builder.Default
    @Min(1)
    @Column(name = "otp_days", nullable = false)
    private int otpDays = 7;

    @Builder.Default
    @Min(1)
    @Column(name = "session_pii_days", nullable = false)
    private int sessionPiiDays = 90;

    @Builder.Default
    @Min(1)
    @Column(name = "feedback_days", nullable = false)
    private int feedbackDays = 365;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @PrePersist
    @PreUpdate
    protected void onSave() {
        this.updatedAt = OffsetDateTime.now(ZoneOffset.UTC);
    }
}
