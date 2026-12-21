package com.venuenexus.notifications.service;

import com.venuenexus.common.ApiException;
import com.venuenexus.common.ErrorCode;
import com.venuenexus.notifications.domain.NotificationEntity;
import com.venuenexus.notifications.domain.NotificationRead;
import com.venuenexus.notifications.repository.NotificationReadRepository;
import com.venuenexus.notifications.repository.NotificationRepository;
import com.venuenexus.port.LocationDirectoryPort;
import com.venuenexus.security.ScopeContext;
import com.venuenexus.security.StaffRole;
import com.venuenexus.session.service.RedisKeys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Staff notification query &amp; read-marking service enforcing tenant, venue, and audience hierarchy
 * (Step 3.6: higher roles also see lower role audiences).
 */
@Service
public class NotificationQueryService {

    private static final Logger log = LoggerFactory.getLogger(NotificationQueryService.class);

    private final NotificationRepository notificationRepository;
    private final NotificationReadRepository readRepository;
    private final LocationDirectoryPort locationDirectory;
    private final StringRedisTemplate redisTemplate;
    private final Clock clock;

    @Autowired
    public NotificationQueryService(
            NotificationRepository notificationRepository,
            NotificationReadRepository readRepository,
            LocationDirectoryPort locationDirectory,
            Optional<StringRedisTemplate> redisTemplate,
            Clock clock
    ) {
        this.notificationRepository = Objects.requireNonNull(notificationRepository);
        this.readRepository = Objects.requireNonNull(readRepository);
        this.locationDirectory = Objects.requireNonNull(locationDirectory);
        this.redisTemplate = redisTemplate.orElse(null);
        this.clock = Objects.requireNonNull(clock);
    }

    @Transactional(readOnly = true)
    public NotificationPage listForStaff(ScopeContext.ScopePrincipal principal, UUID venueId) {
        Objects.requireNonNull(principal, "principal must not be null");
        if (principal.isPlatformAdmin() || principal.tenantId() == null) {
            throw new ApiException(ErrorCode.FORBIDDEN, "Tenant-scoped staff principal required");
        }

        Set<String> audiences = allowedAudiences(principal);
        if (audiences.isEmpty()) {
            return new NotificationPage(List.of(), 0L);
        }

        List<NotificationEntity> entities;
        if (venueId != null) {
            locationDirectory.findByTenantAndId(principal.tenantId(), venueId)
                    .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Location not found"));
            if (!principal.canAccessVenue(venueId)) {
                throw new ApiException(ErrorCode.FORBIDDEN, "Staff member is not assigned to this venue");
            }
            entities = notificationRepository.findTop100ByTenantIdAndVenueIdInAndAudienceInOrderByCreatedAtDesc(
                    principal.tenantId(), Set.of(venueId), audiences
            );
        } else if (principal.isTenantAdmin()) {
            entities = notificationRepository.findTop100ByTenantIdAndAudienceInOrderByCreatedAtDesc(
                    principal.tenantId(), audiences
            );
        } else if (principal.venueIds().isEmpty()) {
            entities = List.of();
        } else {
            entities = notificationRepository.findTop100ByTenantIdAndVenueIdInAndAudienceInOrderByCreatedAtDesc(
                    principal.tenantId(), principal.venueIds(), audiences
            );
        }

        if (entities.isEmpty()) {
            return new NotificationPage(List.of(), 0L);
        }

        List<UUID> ids = entities.stream().map(NotificationEntity::getId).toList();
        Set<UUID> readIds = readRepository.findByUserIdAndNotificationIdIn(principal.userId(), ids).stream()
                .map(NotificationRead::getNotificationId)
                .collect(Collectors.toSet());

        List<NotificationItem> items = entities.stream()
                .map(e -> new NotificationItem(
                        e.getId(),
                        e.getVenueId(),
                        e.getKind(),
                        e.getAudience(),
                        e.getRefId(),
                        e.getText(),
                        e.getCreatedAt(),
                        readIds.contains(e.getId())
                ))
                .toList();

        long unreadCount = items.stream().filter(i -> !i.read()).count();
        if (venueId != null) {
            cacheUnreadCounter(principal.tenantId(), venueId, principal.userId(), unreadCount);
        }
        return new NotificationPage(items, unreadCount);
    }

    @Transactional
    public void markRead(ScopeContext.ScopePrincipal principal, UUID notificationId) {
        Objects.requireNonNull(principal, "principal must not be null");
        if (principal.isPlatformAdmin() || principal.tenantId() == null) {
            throw new ApiException(ErrorCode.FORBIDDEN, "Tenant-scoped staff principal required");
        }
        NotificationEntity entity = notificationRepository.findByTenantIdAndId(principal.tenantId(), notificationId)
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Notification not found"));

        if (!principal.canAccessVenue(entity.getVenueId())) {
            throw new ApiException(ErrorCode.FORBIDDEN, "Staff member is not assigned to this venue");
        }
        if (!allowedAudiences(principal).contains(entity.getAudience())) {
            throw new ApiException(ErrorCode.FORBIDDEN, "Notification not visible to caller role");
        }

        if (!readRepository.existsByNotificationIdAndUserId(notificationId, principal.userId())) {
            readRepository.save(new NotificationRead(notificationId, principal.userId(), Instant.now(clock)));
        }
        evictUnreadCounter(principal.tenantId(), entity.getVenueId(), principal.userId());
    }

    public static Set<String> allowedAudiences(ScopeContext.ScopePrincipal principal) {
        Set<String> result = new LinkedHashSet<>();
        if (principal.hasRole(StaffRole.TENANT_ADMIN) || principal.hasRole(StaffRole.VENUE_MANAGER)) {
            result.add("STAFF_ALL");
            result.add("ROLE:STAFF");
            result.add("ROLE:SUPERVISOR");
            result.add("ROLE:VENUE_MANAGER");
        } else if (principal.hasRole(StaffRole.SUPERVISOR)) {
            result.add("STAFF_ALL");
            result.add("ROLE:STAFF");
            result.add("ROLE:SUPERVISOR");
        } else if (principal.hasRole(StaffRole.STAFF)) {
            result.add("STAFF_ALL");
            result.add("ROLE:STAFF");
        }
        return Set.copyOf(result);
    }

    private void cacheUnreadCounter(UUID tenantId, UUID venueId, UUID userId, long unread) {
        if (redisTemplate == null) {
            return;
        }
        try {
            redisTemplate.opsForValue().set(
                    RedisKeys.notificationUnread(tenantId, venueId, userId),
                    Long.toString(unread),
                    Duration.ofSeconds(30)
            );
        } catch (RuntimeException ex) {
            log.debug("Redis unavailable updating notification unread cache", ex);
        }
    }

    private void evictUnreadCounter(UUID tenantId, UUID venueId, UUID userId) {
        if (redisTemplate == null) {
            return;
        }
        try {
            redisTemplate.delete(RedisKeys.notificationUnread(tenantId, venueId, userId));
        } catch (RuntimeException ex) {
            log.debug("Redis unavailable clearing notification unread cache", ex);
        }
    }

    public record NotificationPage(List<NotificationItem> items, long unreadCount) {
    }

    public record NotificationItem(
            UUID notificationId,
            UUID venueId,
            String kind,
            String audience,
            UUID refId,
            String text,
            Instant createdAt,
            boolean read
    ) {
    }
}
