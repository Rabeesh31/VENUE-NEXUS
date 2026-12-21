package com.venuenexus.notifications.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Staff notification projection row mapped to V014 {@code notification}.
 */
@Entity
@Table(name = "notification")
public class NotificationEntity {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "venue_id", nullable = false, updatable = false)
    private UUID venueId;

    @Column(name = "audience", nullable = false, length = 20)
    private String audience;

    @Column(name = "kind", nullable = false, length = 24)
    private String kind;

    @Column(name = "ref_id", nullable = false)
    private UUID refId;

    @Column(name = "text", nullable = false, length = 160)
    private String text;

    @Column(name = "source_event_id", nullable = false, unique = true, length = 80)
    private String sourceEventId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected NotificationEntity() {
    }

    public NotificationEntity(
            UUID id,
            UUID tenantId,
            UUID venueId,
            String audience,
            String kind,
            UUID refId,
            String text,
            String sourceEventId,
            Instant createdAt
    ) {
        this.id = Objects.requireNonNull(id);
        this.tenantId = Objects.requireNonNull(tenantId);
        this.venueId = Objects.requireNonNull(venueId);
        this.audience = Objects.requireNonNull(audience);
        this.kind = Objects.requireNonNull(kind);
        this.refId = Objects.requireNonNull(refId);
        this.text = Objects.requireNonNull(text);
        this.sourceEventId = Objects.requireNonNull(sourceEventId);
        this.createdAt = Objects.requireNonNull(createdAt);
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

    public String getAudience() {
        return audience;
    }

    public String getKind() {
        return kind;
    }

    public UUID getRefId() {
        return refId;
    }

    public String getText() {
        return text;
    }

    public String getSourceEventId() {
        return sourceEventId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
