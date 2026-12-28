package com.venuenexus.otp.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.venuenexus.common.entity.BaseAuditableEntity;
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
import jakarta.persistence.Table;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * OTP challenge record. Never stores plaintext OTPs or plaintext mobile numbers.
 * Mobile lookup uses {@code mobileHash}; encrypted mobile is stored separately in {@code mobileEnc}.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "otp_challenge")
public class OtpChallenge extends BaseAuditableEntity {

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

    @JsonIgnore
    @NotBlank
    @Column(name = "mobile_hash", nullable = false, length = 64)
    private String mobileHash;

    @JsonIgnore
    @NotNull
    @Column(name = "mobile_enc", nullable = false)
    private byte[] mobileEnc;

    @JsonIgnore
    @NotBlank
    @Column(name = "otp_hash", nullable = false, length = 64)
    private String otpHash;

    @JsonIgnore
    @NotBlank
    @Column(name = "salt", nullable = false, length = 32)
    private String salt;

    @Builder.Default
    @NotBlank
    @Column(name = "channel", nullable = false, length = 16)
    private String channel = "SMS";

    @Builder.Default
    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private OtpChallengeStatus status = OtpChallengeStatus.SENT;

    @Min(0)
    @Builder.Default
    @Column(name = "attempts", nullable = false)
    private short attempts = 0;

    @Min(1)
    @Builder.Default
    @Column(name = "max_attempts", nullable = false)
    private short maxAttempts = 3;

    @Column(name = "locked_until")
    private OffsetDateTime lockedUntil;

    @Column(name = "verified_at")
    private OffsetDateTime verifiedAt;

    @NotNull
    @Column(name = "expires_at", nullable = false)
    private OffsetDateTime expiresAt;

    public void incrementAttempts() {
        this.attempts = (short) (this.attempts + 1);
    }

    public void markLocked(OffsetDateTime lockedUntil, OffsetDateTime now) {
        this.status = OtpChallengeStatus.LOCKED;
        this.lockedUntil = lockedUntil;
        setUpdatedAt(now);
    }

    public void markVerified(OffsetDateTime verifiedAt) {
        this.status = OtpChallengeStatus.VERIFIED;
        this.verifiedAt = verifiedAt;
        setUpdatedAt(verifiedAt);
    }

    public void markExpired(OffsetDateTime now) {
        this.status = OtpChallengeStatus.EXPIRED;
        setUpdatedAt(now);
    }

    @Override
    public String toString() {
        return "OtpChallenge{id=" + getId() + ", tenantId=" + tenantId + ", venueId=" + venueId
                + ", resourceId=" + resourceId + ", qrCredentialId=" + qrCredentialId
                + ", status=" + status + ", attempts=" + attempts + "}";
    }
}
