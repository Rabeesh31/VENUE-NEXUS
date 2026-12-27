package com.venuenexus.resource.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.venuenexus.common.entity.BaseAuditableEntity;
import com.venuenexus.identity.entity.AppUser;
import com.venuenexus.resource.domain.Resource;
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
import jakarta.persistence.UniqueConstraint;
import jakarta.validation.constraints.Min;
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
 * Sprint 2 QR credential bound to a physical resource.
 * Stores ONLY the SHA-256 hash of the 32-byte Base64URL token; never persists raw tokens.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(
    name = "qr_credential",
    uniqueConstraints = {
        @UniqueConstraint(name = "uq_qr_credential_token_hash", columnNames = {"token_hash"})
    }
)
public class QrCredential extends BaseAuditableEntity {

    @NotNull
    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tenant_id", insertable = false, updatable = false)
    private Tenant tenant;

    @NotNull
    @Column(name = "resource_id", nullable = false)
    private UUID resourceId;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "resource_id", insertable = false, updatable = false)
    private Resource resource;

    @JsonIgnore
    @NotBlank
    @Column(name = "token_hash", nullable = false, unique = true, length = 64)
    private String tokenHash;

    @Min(1)
    @Builder.Default
    @Column(name = "version", nullable = false)
    private int version = 1;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Builder.Default
    @Column(name = "status", nullable = false, length = 16)
    private QrCredentialStatus status = QrCredentialStatus.ACTIVE;

    @Column(name = "issued_by_user_id")
    private UUID issuedByUserId;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "issued_by_user_id", insertable = false, updatable = false)
    private AppUser issuedByUser;

    @Column(name = "issued_at", nullable = false)
    private OffsetDateTime issuedAt;

    @Column(name = "revoked_at")
    private OffsetDateTime revokedAt;

    @Column(name = "revocation_reason", length = 255)
    private String revocationReason;

    @Column(name = "replaced_by_credential_id")
    private UUID replacedByCredentialId;

    @PrePersist
    protected void ensureIssuedAt() {
        super.onCreate();
        if (this.issuedAt == null) {
            this.issuedAt = OffsetDateTime.now(ZoneOffset.UTC);
        }
        if (this.status == null) {
            this.status = QrCredentialStatus.ACTIVE;
        }
    }

    public void revoke(String reason, UUID replacementId) {
        this.status = QrCredentialStatus.REVOKED;
        this.revokedAt = OffsetDateTime.now(ZoneOffset.UTC);
        this.revocationReason = reason;
        this.replacedByCredentialId = replacementId;
    }

    @Override
    public String toString() {
        return "QrCredential{id=" + getId() + ", tenantId=" + tenantId + ", resourceId=" + resourceId
                + ", version=" + version + ", status=" + status + "}";
    }
}
