package com.venuenexus.notification.repository;

import com.venuenexus.common.repository.TenantScopedRepository;
import com.venuenexus.notification.entity.NotificationRead;
import com.venuenexus.notification.entity.NotificationReadId;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

/**
 * Tenant-scoped repository for {@link NotificationRead} acknowledgements.
 */
@Repository
public interface NotificationReadRepository extends TenantScopedRepository<NotificationRead, NotificationReadId> {

    List<NotificationRead> findByTenantIdAndIdUserId(UUID tenantId, UUID userId);

    boolean existsByTenantIdAndIdNotificationIdAndIdUserId(UUID tenantId, UUID notificationId, UUID userId);
}
