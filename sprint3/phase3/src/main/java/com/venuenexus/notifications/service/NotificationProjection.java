package com.venuenexus.notifications.service;

import com.venuenexus.notifications.domain.NotificationEntity;
import com.venuenexus.notifications.repository.NotificationRepository;
import com.venuenexus.port.ResourcePort;
import com.venuenexus.session.service.RedisKeys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Idempotent staff notification projection consuming domain events (TR-3-12, Step 3.6).
 *
 * <p>De-duplicates using {@code source_event_id} unique constraint, resolves table/order labels
 * via {@link ResourcePort} without storing any customer contact data, and treats Redis unread
 * counters strictly as best-effort cache.
 */
@Service
public class NotificationProjection {

    private static final Logger log = LoggerFactory.getLogger(NotificationProjection.class);
    private static final int MAX_TEXT_LENGTH = 160;

    private final NotificationRepository notificationRepository;
    private final ResourcePort resourcePort;
    private final StringRedisTemplate redisTemplate;
    private final Clock clock;

    @Autowired
    public NotificationProjection(
            NotificationRepository notificationRepository,
            ResourcePort resourcePort,
            Optional<StringRedisTemplate> redisTemplate,
            Clock clock
    ) {
        this.notificationRepository = Objects.requireNonNull(notificationRepository);
        this.resourcePort = Objects.requireNonNull(resourcePort);
        this.redisTemplate = redisTemplate.orElse(null);
        this.clock = Objects.requireNonNull(clock);
    }

    /**
     * Projects an outbox/Redpanda domain event into {@code notification} if applicable.
     *
     * @return {@code true} if a new notification row was inserted; {@code false} if ignored or duplicate.
     */
    @Transactional
    public boolean project(NotificationEvent event) {
        Objects.requireNonNull(event, "event must not be null");
        if (event.sourceEventId() == null || event.sourceEventId().isBlank()
                || event.tenantId() == null || event.venueId() == null || event.eventType() == null) {
            return false;
        }
        if (notificationRepository.existsBySourceEventId(event.sourceEventId())) {
            return false;
        }

        MappedNotification mapped = mapEvent(event);
        if (mapped == null) {
            return false;
        }

        Instant createdAt = event.occurredAt() != null ? event.occurredAt() : Instant.now(clock);
        NotificationEntity entity = new NotificationEntity(
                UUID.randomUUID(),
                event.tenantId(),
                event.venueId(),
                mapped.audience(),
                mapped.kind(),
                mapped.refId(),
                truncate(mapped.text()),
                event.sourceEventId(),
                createdAt
        );

        try {
            notificationRepository.saveAndFlush(entity);
        } catch (DataIntegrityViolationException duplicate) {
            // Unique constraint on source_event_id guarantees idempotency under concurrent delivery.
            return false;
        }

        invalidateVenueUnreadCache(event.tenantId(), event.venueId());
        return true;
    }

    private MappedNotification mapEvent(NotificationEvent event) {
        String tableLabel = resolveTableLabel(event.tenantId(), event.resourceId(), event.tableLabel());
        UUID refId = event.refId() != null ? event.refId() : UUID.nameUUIDFromBytes(event.sourceEventId().getBytes());

        return switch (event.eventType()) {
            case "order.placed" -> new MappedNotification(
                    "STAFF_ALL",
                    "NEW_ORDER",
                    refId,
                    "New order · " + tableLabel + (hasValue(event.orderNumber()) ? " (" + event.orderNumber() + ")" : "")
            );
            case "ticket.ready" -> new MappedNotification(
                    "STAFF_ALL",
                    "TICKET_READY",
                    refId,
                    "Ready · " + tableLabel + (hasValue(event.department()) ? " (" + event.department() + ")" : "")
            );
            case "payment.failed" -> new MappedNotification(
                    "ROLE:SUPERVISOR",
                    "PAYMENT_FAILED",
                    refId,
                    "Payment failed · " + tableLabel
            );
            case "refund.requested" -> new MappedNotification(
                    "ROLE:VENUE_MANAGER",
                    "REFUND_PENDING",
                    refId,
                    "Refund waiting for approval" + (hasValue(event.orderNumber()) ? " · " + event.orderNumber() : "")
            );
            case "payment.captured" -> {
                if (!event.needsReview()) {
                    yield null;
                }
                yield new MappedNotification(
                        "ROLE:SUPERVISOR",
                        "NEEDS_REVIEW",
                        refId,
                        "Needs review · " + tableLabel
                );
            }
            case "payment.needs_review" -> new MappedNotification(
                    "ROLE:SUPERVISOR",
                    "NEEDS_REVIEW",
                    refId,
                    "Needs review · " + tableLabel
            );
            default -> null;
        };
    }

    private String resolveTableLabel(UUID tenantId, UUID resourceId, String fallbackLabel) {
        if (resourceId != null) {
            Optional<ResourcePort.ResourceInfo> info = resourcePort.find(tenantId, resourceId);
            if (info.isPresent() && hasValue(info.get().name())) {
                return info.get().name();
            }
        }
        return hasValue(fallbackLabel) ? fallbackLabel.trim() : "Table";
    }

    private void invalidateVenueUnreadCache(UUID tenantId, UUID venueId) {
        if (redisTemplate == null) {
            return;
        }
        try {
            // Touch marker key pattern is recomputed per-user cleanly on read; best-effort invalidation only.
            redisTemplate.delete(RedisKeys.liveOpsCache(tenantId, venueId));
        } catch (RuntimeException ex) {
            log.debug("Redis unavailable during notification cache update; DB remains authoritative", ex);
        }
    }

    private static boolean hasValue(String s) {
        return s != null && !s.isBlank();
    }

    private static String truncate(String s) {
        if (s.length() <= MAX_TEXT_LENGTH) {
            return s;
        }
        return s.substring(0, MAX_TEXT_LENGTH);
    }

    private record MappedNotification(String audience, String kind, UUID refId, String text) {
    }

    /**
     * Normalized event envelope with IDs/labels only (zero customer contact data).
     */
    public record NotificationEvent(
            String sourceEventId,
            String eventType,
            UUID tenantId,
            UUID venueId,
            UUID refId,
            UUID resourceId,
            String tableLabel,
            String orderNumber,
            String department,
            boolean needsReview,
            Instant occurredAt
    ) {
    }
}
