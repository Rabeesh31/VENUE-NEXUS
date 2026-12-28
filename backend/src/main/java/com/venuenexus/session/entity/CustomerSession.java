package com.venuenexus.session.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.venuenexus.common.entity.BaseAuditableEntity;
import com.venuenexus.identity.entity.AppUser;
import com.venuenexus.otp.entity.OtpChallenge;
import com.venuenexus.resource.entity.QrCredential;
import com.venuenexus.resource.domain.Resource;
import com.venuenexus.venue.entity.Location;
import com.venuenexus.venue.entity.Tenant;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

/**
 * Customer table/room session entity with optimistic locking ({@link Version}).
 * Partial unique index {@code uq_active_session_per_number} enforces at most one
 * active/pending-confirmation session per (tenant_id, venue_id, mobile_hash).
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "customer_session")
public class CustomerSession extends BaseAuditableEntity {

    @NotNull
    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tenant_id", insertable = false, updatable = false)
    private Tenant tenant;

    @NotNull
    @Column(name = "venue_id", nullable = false)
    private UUID venueId;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "venue_id", insertable = false, updatable = false)
    private Location venue;

    @NotNull
    @Column(name = "resource_id", nullable = false)
    private UUID resourceId;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "resource_id", insertable = false, updatable = false)
    private Resource resource;

    @Column(name = "qr_credential_id")
    private UUID qrCredentialId;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "qr_credential_id", insertable = false, updatable = false)
    private QrCredential qrCredential;

    @Column(name = "otp_challenge_id")
    private UUID otpChallengeId;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "otp_challenge_id", insertable = false, updatable = false)
    private OtpChallenge otpChallenge;

    @JsonIgnore
    @NotBlank
    @Column(name = "mobile_hash", nullable = false, length = 64)
    private String mobileHash;

    @JsonIgnore
    @Column(name = "mobile_enc")
    private byte[] mobileEnc;

    @Column(name = "mobile_masked", length = 24)
    private String mobileMasked;

    @Builder.Default
    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "state", nullable = false, length = 32)
    private SessionState state = SessionState.PENDING_STAFF_CONFIRMATION;

    @Column(name = "confirmed_by")
    private UUID confirmedBy;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "confirmed_by", insertable = false, updatable = false)
    private AppUser confirmedByUser;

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

    public void applyTransition(
            SessionState targetState,
            SessionEndReason targetEndReason,
            UUID actorId,
            OffsetDateTime now
    ) {
        this.state = targetState;
        this.endReason = targetEndReason;
        if (targetState == SessionState.ACTIVE) {
            this.confirmedBy = actorId;
            if (this.activatedAt == null) {
                this.activatedAt = now;
            }
            this.lastActivityAt = now;
        } else if (targetState.isTerminal()) {
            this.endedAt = now;
        }
        setUpdatedAt(now);
    }

    public void touchActivity(OffsetDateTime activityTime) {
        this.lastActivityAt = activityTime;
        setUpdatedAt(activityTime);
    }

    @PrePersist
    protected void ensureSessionDefaults() {
        super.onCreate();
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        if (this.lastActivityAt == null) {
            this.lastActivityAt = now;
        }
        if (this.state == null) {
            this.state = SessionState.PENDING_STAFF_CONFIRMATION;
        }
    }

    @Override
    public String toString() {
        return "CustomerSession{id=" + getId() + ", tenantId=" + tenantId + ", venueId=" + venueId
                + ", resourceId=" + resourceId + ", state=" + state + ", version=" + version + "}";
    }
}
