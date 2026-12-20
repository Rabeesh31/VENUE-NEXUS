package com.venuenexus.notification.repository;

import com.venuenexus.common.repository.TenantScopedRepository;
import com.venuenexus.notification.entity.Notification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

/**
 * Tenant-scoped repository for {@link Notification} records.
 */
@Repository
public interface NotificationRepository extends TenantScopedRepository<Notification, UUID> {

    Optional<Notification> findByTenantIdAndSourceEventId(UUID tenantId, String sourceEventId);

    boolean existsByTenantIdAndSourceEventId(UUID tenantId, String sourceEventId);

    Page<Notification> findByTenantIdAndVenueIdOrderByCreatedAtDesc(UUID tenantId, UUID venueId, Pageable pageable);

    Page<Notification> findByTenantIdAndVenueIdAndAudienceInOrderByCreatedAtDesc(
            UUID tenantId, UUID venueId, Collection<String> audiences, Pageable pageable);
}
