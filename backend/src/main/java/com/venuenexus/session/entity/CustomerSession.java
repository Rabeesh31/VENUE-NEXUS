package com.venuenexus.session.entity;

import com.venuenexus.common.entity.BaseAuditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Persistence view used to validate customer session credentials and apply lifecycle transitions. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "customer_session")
public class CustomerSession extends BaseAuditableEntity {

    @NotNull
    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @NotNull
    @Column(name = "venue_id", nullable = false, updatable = false)
    private UUID venueId;

    @NotNull
    @Column(name = "resource_id", nullable = false, updatable = false)
    private UUID resourceId;

    @Column(name = "otp_challenge_id", updatable = false)
    private UUID otpChallengeId;

    @Column(name = "mobile_hash", nullable = false, updatable = false, length = 64)
    private String mobileHash;

    @Column(name = "mobile_enc")
    private byte[] mobileEnc;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "state", nullable = false, length = 32)
    private SessionState state = SessionState.PENDING_STAFF_CONFIRMATION;

    @Column(name = "confirmed_by")
    private UUID confirmedBy;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Column(name = "activated_at")
    private OffsetDateTime activatedAt;

    @NotNull
    @Column(name = "last_activity_at", nullable = false)
    private OffsetDateTime lastActivityAt;

    @NotNull
    @Column(name = "expires_at", nullable = false)
    private OffsetDateTime expiresAt;

    @Column(name = "ended_at")
    private OffsetDateTime endedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "end_reason", length = 24)
    private SessionEndReason endReason;
}
