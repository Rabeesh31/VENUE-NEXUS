package com.venuenexus.notifications.repository;

import com.venuenexus.notifications.domain.NotificationRead;
import com.venuenexus.notifications.domain.NotificationReadId;
import org.springframework.data.repository.Repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface NotificationReadRepository extends Repository<NotificationRead, NotificationReadId> {

    NotificationRead save(NotificationRead entity);

    boolean existsByNotificationIdAndUserId(UUID notificationId, UUID userId);

    List<NotificationRead> findByUserIdAndNotificationIdIn(UUID userId, Collection<UUID> notificationIds);
}
