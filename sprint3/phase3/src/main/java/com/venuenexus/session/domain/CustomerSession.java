package com.venuenexus.session.domain;

import com.venuenexus.session.api.EndReason;
import com.venuenexus.session.api.SessionState;
import com.venuenexus.session.api.SessionView;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Persistent entity for {@code customer_session}.
 *
 * <p>Only {@code SessionServiceImpl} may mutate {@link #state} through {@link #applyTransition}.
 */
@Entity
@Table(name = "customer_session")
public class CustomerSession {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "venue_id", nullable = false, updatable = false)
    private UUID venueId;

    @Column(name = "resource_id", nullable = false, updatable = false)
    private UUID resourceId;

    @Column(name = "qr_credential_id", updatable = false)
    private UUID qrCredentialId;

    @Column(name = "otp_challenge_id", updatable = false)
    private UUID otpChallengeId;

    @Column(name = "mobile_hash", nullable = false, updatable = false, length = 64, columnDefinition = "char(64)")
    private String mobileHash;

    @Column(name = "mobile_masked", nullable = false, updatable = false, length = 24)
    private String mobileMasked;

    @Enumerated(EnumType.STRING)
    @Column(name = "state", nullable = false, length = 32)
    private SessionState state;

    @Column(name = "confirmed_by")
    private UUID confirmedBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "activated_at")
    private Instant activatedAt;

    @Column(name = "last_activity_at", nullable = false)
    private Instant lastActivityAt;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    @Column(name = "ended_at")
    private Instant endedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "end_reason", length = 24)
    private EndReason endReason;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    protected CustomerSession() {
        // JPA
    }

    private CustomerSession(
            UUID id,
            UUID tenantId,
            UUID venueId,
            UUID resourceId,
            UUID qrCredentialId,
            UUID otpChallengeId,
            String mobileHash,
            String mobileMasked,
            Instant createdAt,
            Instant expiresAt
    ) {
        this.id = Objects.requireNonNull(id);
        this.tenantId = Objects.requireNonNull(tenantId);
        this.venueId = Objects.requireNonNull(venueId);
        this.resourceId = Objects.requireNonNull(resourceId);
        this.qrCredentialId = qrCredentialId;
        this.otpChallengeId = otpChallengeId;
        this.mobileHash = Objects.requireNonNull(mobileHash);
        this.mobileMasked = Objects.requireNonNull(mobileMasked);
        this.createdAt = Objects.requireNonNull(createdAt);
        this.updatedAt = createdAt;
        this.lastActivityAt = createdAt;
        this.expiresAt = Objects.requireNonNull(expiresAt);
    }

    public static CustomerSession newPending(
            UUID id,
            UUID tenantId,
            UUID venueId,
            UUID resourceId,
            String mobileHash,
            String mobileMasked,
            Instant createdAt,
            Instant expiresAt
    ) {
        return new CustomerSession(id, tenantId, venueId, resourceId, null, null, mobileHash, mobileMasked, createdAt, expiresAt);
    }

    public static CustomerSession newPending(
            UUID id,
            UUID tenantId,
            UUID venueId,
            UUID resourceId,
            UUID qrCredentialId,
            UUID otpChallengeId,
            String mobileHash,
            String mobileMasked,
            Instant createdAt,
            Instant expiresAt
    ) {
        return new CustomerSession(id, tenantId, venueId, resourceId, qrCredentialId, otpChallengeId, mobileHash, mobileMasked, createdAt, expiresAt);
    }

    /**
     * Applies a validated state transition. Intended to be invoked solely by {@code SessionServiceImpl}.
     */
    public void applyTransition(SessionState targetState, EndReason targetEndReason, UUID actorId, Instant now) {
        SessionTransitions.assertAllowed(this.state, targetState, targetEndReason);
        this.state = targetState;
        this.updatedAt = now;
        if (targetState == SessionState.ACTIVE) {
            this.confirmedBy = actorId;
            this.activatedAt = now;
            this.lastActivityAt = now;
        } else if (targetState == SessionState.CLOSED) {
            this.endedAt = now;
            this.endReason = targetEndReason;
        }
    }

    public void touchActivity(Instant activityTime) {
        this.lastActivityAt = Objects.requireNonNull(activityTime);
        this.updatedAt = activityTime;
    }

    public SessionView toView() {
        return new SessionView(
                id,
                tenantId,
                venueId,
                resourceId,
                mobileMasked,
                state,
                endReason,
                confirmedBy,
                createdAt,
                activatedAt,
                lastActivityAt,
                expiresAt,
                endedAt
        );
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public UUID getVenueId() {
        return venueId;
    }

    public UUID getResourceId() {
        return resourceId;
    }

    public UUID getQrCredentialId() {
        return qrCredentialId;
    }

    public UUID getOtpChallengeId() {
        return otpChallengeId;
    }

    public String getMobileHash() {
        return mobileHash;
    }

    public String getMobileMasked() {
        return mobileMasked;
    }

    public SessionState getState() {
        return state;
    }

    public UUID getConfirmedBy() {
        return confirmedBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getActivatedAt() {
        return activatedAt;
    }

    public Instant getLastActivityAt() {
        return lastActivityAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public Instant getEndedAt() {
        return endedAt;
    }

    public EndReason getEndReason() {
        return endReason;
    }

    public Long getVersion() {
        return version;
    }
}
