package com.venuenexus.ops.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.venuenexus.common.ApiException;
import com.venuenexus.common.ErrorCode;
import com.venuenexus.config.NexusSprint3Properties;
import com.venuenexus.port.LocationDirectoryPort;
import com.venuenexus.port.OpsDataQueryPort;
import com.venuenexus.security.ScopeContext;
import com.venuenexus.security.StaffAccessPolicy;
import com.venuenexus.session.service.RedisKeys;
import com.venuenexus.session.service.SessionLiveMetricsReader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Live operations summary (5s Redis cache keyed by tenant AND venue) and Needs Attention feed
 * ({@code OPS_VIEW}, TR-3-11, Step 3.6).
 */
@Service
public class OpsLiveService {

    private static final Logger log = LoggerFactory.getLogger(OpsLiveService.class);
    private static final ZoneId DEFAULT_VENUE_ZONE = ZoneId.of("Asia/Kolkata");
    private static final Duration LIVE_CACHE_TTL = Duration.ofSeconds(5);

    private final SessionLiveMetricsReader sessionMetricsReader;
    private final OpsDataQueryPort opsDataQueryPort;
    private final LocationDirectoryPort locationDirectory;
    private final StaffAccessPolicy staffAccessPolicy;
    private final NexusSprint3Properties sprint3Properties;
    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    @Autowired
    public OpsLiveService(
            SessionLiveMetricsReader sessionMetricsReader,
            OpsDataQueryPort opsDataQueryPort,
            LocationDirectoryPort locationDirectory,
            StaffAccessPolicy staffAccessPolicy,
            NexusSprint3Properties sprint3Properties,
            Optional<StringRedisTemplate> redisTemplate,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this.sessionMetricsReader = Objects.requireNonNull(sessionMetricsReader);
        this.opsDataQueryPort = Objects.requireNonNull(opsDataQueryPort);
        this.locationDirectory = Objects.requireNonNull(locationDirectory);
        this.staffAccessPolicy = Objects.requireNonNull(staffAccessPolicy);
        this.sprint3Properties = Objects.requireNonNull(sprint3Properties);
        this.redisTemplate = redisTemplate.orElse(null);
        this.objectMapper = Objects.requireNonNull(objectMapper);
        this.clock = Objects.requireNonNull(clock);
    }

    @Transactional(readOnly = true)
    public LiveOpsView getLiveSummary(ScopeContext.ScopePrincipal principal, UUID venueId) {
        LocationDirectoryPort.LocationInfo location = validateAndResolveVenue(principal, venueId);
        UUID tenantId = principal.tenantId();
        String cacheKey = RedisKeys.liveOpsCache(tenantId, venueId);

        LiveOpsView cached = readCache(cacheKey);
        if (cached != null) {
            return cached;
        }

        ZoneId venueZone = resolveVenueZone(location.timezone());
        Instant now = Instant.now(clock);
        LocalDate localToday = now.atZone(venueZone).toLocalDate();
        Instant dayStartUtc = localToday.atStartOfDay(venueZone).toInstant();
        Instant dayEndUtc = localToday.plusDays(1).atStartOfDay(venueZone).toInstant();

        SessionLiveMetricsReader.SessionCounts counts = sessionMetricsReader.countForVenue(tenantId, venueId);
        long activeSessions = counts.activeSessions();
        long pendingConfirmations = counts.pendingConfirmations();

        OpsDataQueryPort.LiveVenueMetrics metrics = opsDataQueryPort.fetchLiveMetrics(
                tenantId, venueId, dayStartUtc, dayEndUtc, sprint3Properties.getTicket().getLateAfterMinutes()
        );

        LiveOpsView summary = new LiveOpsView(
                venueId,
                venueZone.getId(),
                activeSessions,
                pendingConfirmations,
                metrics.ordersByStatus(),
                metrics.lateTickets(),
                metrics.unpaidTotalPaise(),
                metrics.paidTodayPaise(),
                metrics.failedPaymentsToday(),
                metrics.refundsAwaitingApproval(),
                metrics.paymentsNeedingReview(),
                now
        );
        writeCache(cacheKey, summary);
        return summary;
    }

    @Transactional(readOnly = true)
    public AttentionView getAttention(ScopeContext.ScopePrincipal principal, UUID venueId) {
        validateAndResolveVenue(principal, venueId);
        Instant now = Instant.now(clock);
        List<OpsDataQueryPort.AttentionItem> items = opsDataQueryPort.fetchAttentionItems(
                principal.tenantId(), venueId, now);
        return new AttentionView(venueId, items, now);
    }

    private LocationDirectoryPort.LocationInfo validateAndResolveVenue(
            ScopeContext.ScopePrincipal principal,
            UUID venueId
    ) {
        Objects.requireNonNull(principal, "principal must not be null");
        if (principal.isPlatformAdmin() || principal.tenantId() == null) {
            throw new ApiException(ErrorCode.FORBIDDEN, "Tenant-scoped staff principal required");
        }
        if (venueId == null) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "venueId is required");
        }
        LocationDirectoryPort.LocationInfo location = locationDirectory.findByTenantAndId(principal.tenantId(), venueId)
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Location not found"));
        staffAccessPolicy.assertVenueAllowed(principal.roles(), principal.venueIds(), venueId);
        return location;
    }

    static ZoneId resolveVenueZone(String rawTimezone) {
        if (rawTimezone == null || rawTimezone.isBlank()) {
            return DEFAULT_VENUE_ZONE;
        }
        try {
            return ZoneId.of(rawTimezone.trim());
        } catch (Exception ex) {
            return DEFAULT_VENUE_ZONE;
        }
    }

    private LiveOpsView readCache(String cacheKey) {
        if (redisTemplate == null) {
            return null;
        }
        try {
            String raw = redisTemplate.opsForValue().get(cacheKey);
            if (raw == null || raw.isBlank()) {
                return null;
            }
            return objectMapper.readValue(raw, LiveOpsView.class);
        } catch (Exception ex) {
            log.debug("Live ops cache read failed; computing fresh metrics", ex);
            return null;
        }
    }

    private void writeCache(String cacheKey, LiveOpsView view) {
        if (redisTemplate == null) {
            return;
        }
        try {
            String json = objectMapper.writeValueAsString(view);
            redisTemplate.opsForValue().set(cacheKey, json, LIVE_CACHE_TTL);
        } catch (JsonProcessingException | RuntimeException ex) {
            log.debug("Live ops cache write failed; continuing uncached", ex);
        }
    }

    public record LiveOpsView(
            UUID venueId,
            String timezone,
            long activeSessions,
            long pendingConfirmations,
            Map<String, Long> ordersByStatus,
            long lateTickets,
            long unpaidTotalPaise,
            long paidTodayPaise,
            long failedPaymentsToday,
            long refundsAwaitingApproval,
            long paymentsNeedingReview,
            Instant computedAt
    ) {
    }

    public record AttentionView(
            UUID venueId,
            List<OpsDataQueryPort.AttentionItem> items,
            Instant computedAt
    ) {
    }
}
