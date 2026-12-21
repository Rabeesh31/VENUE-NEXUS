package com.venuenexus.notifications.repository;

import com.venuenexus.notifications.domain.NotificationEntity;
import org.springframework.data.repository.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface NotificationRepository extends Repository<NotificationEntity, UUID> {

    NotificationEntity save(NotificationEntity entity);

    NotificationEntity saveAndFlush(NotificationEntity entity);

    boolean existsBySourceEventId(String sourceEventId);

    Optional<NotificationEntity> findByTenantIdAndId(UUID tenantId, UUID id);

    List<NotificationEntity> findTop100ByTenantIdAndAudienceInOrderByCreatedAtDesc(
            UUID tenantId,
            Collection<String> audiences
    );

    List<NotificationEntity> findTop100ByTenantIdAndVenueIdInAndAudienceInOrderByCreatedAtDesc(
            UUID tenantId,
            Collection<UUID> venueIds,
            Collection<String> audiences
    );
}
