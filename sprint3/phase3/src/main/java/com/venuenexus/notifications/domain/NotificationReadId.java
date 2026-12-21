package com.venuenexus.notifications.domain;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

public class NotificationReadId implements Serializable {

    private UUID notificationId;
    private UUID userId;

    protected NotificationReadId() {
    }

    public NotificationReadId(UUID notificationId, UUID userId) {
        this.notificationId = notificationId;
        this.userId = userId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof NotificationReadId that)) return false;
        return Objects.equals(notificationId, that.notificationId)
                && Objects.equals(userId, that.userId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(notificationId, userId);
    }
}
