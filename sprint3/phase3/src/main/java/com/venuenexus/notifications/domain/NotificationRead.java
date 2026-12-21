package com.venuenexus.notifications.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Per-user notification read marker mapped to V014 {@code notification_read}.
 */
@Entity
@Table(name = "notification_read")
@IdClass(NotificationReadId.class)
public class NotificationRead {

    @Id
    @Column(name = "notification_id", nullable = false)
    private UUID notificationId;

    @Id
    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "read_at", nullable = false)
    private Instant readAt;

    protected NotificationRead() {
    }

    public NotificationRead(UUID notificationId, UUID userId, Instant readAt) {
        this.notificationId = Objects.requireNonNull(notificationId);
        this.userId = Objects.requireNonNull(userId);
        this.readAt = Objects.requireNonNull(readAt);
    }

    public UUID getNotificationId() {
        return notificationId;
    }

    public UUID getUserId() {
        return userId;
    }

    public Instant getReadAt() {
        return readAt;
    }
}
