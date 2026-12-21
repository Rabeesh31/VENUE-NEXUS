package com.venuenexus.settings.service;

import com.venuenexus.common.ApiException;
import com.venuenexus.common.ErrorCode;
import com.venuenexus.common.TraceIdFilter;
import com.venuenexus.port.AuditPort;
import com.venuenexus.port.LocationDirectoryPort;
import com.venuenexus.security.ScopeContext;
import com.venuenexus.settings.domain.FeatureFlag;
import com.venuenexus.settings.repository.FeatureFlagRepository;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Tenant- and location-scoped AI feature flag service ({@code AI_ADMIN}, TR-3-13, TRD §5.7).
 * Missing rows default to {@code false} (OFF).
 */
@Service
public class AiFlagsService {

    public static final Set<String> ALLOWED_FLAGS = Set.of(
            "ai.routing",
            "ai.recommendations",
            "ai.chat"
    );

    private final FeatureFlagRepository repository;
    private final LocationDirectoryPort locationDirectory;
    private final AuditPort auditPort;
    private final Clock clock;

    public AiFlagsService(
            FeatureFlagRepository repository,
            LocationDirectoryPort locationDirectory,
            AuditPort auditPort,
            Clock clock
    ) {
        this.repository = Objects.requireNonNull(repository);
        this.locationDirectory = Objects.requireNonNull(locationDirectory);
        this.auditPort = Objects.requireNonNull(auditPort);
        this.clock = Objects.requireNonNull(clock);
    }

    @Transactional(readOnly = true)
    public List<LocationFlagsView> listFlags(ScopeContext.ScopePrincipal principal, UUID locationId) {
        Objects.requireNonNull(principal, "principal must not be null");
        assertAiAdmin(principal);

        if (locationId != null) {
            LocationDirectoryPort.LocationInfo location = resolveAdministeredLocation(principal, locationId);
            return List.of(toView(location.tenantId(), location.locationId()));
        }

        List<LocationDirectoryPort.LocationInfo> locations = principal.isPlatformAdmin()
                ? locationDirectory.listAll()
                : locationDirectory.listByTenant(principal.tenantId());
        return locations.stream()
                .map(loc -> toView(loc.tenantId(), loc.locationId()))
                .toList();
    }

    @Transactional(readOnly = true)
    public LocationFlagsView getFlagsForLocation(ScopeContext.ScopePrincipal principal, UUID locationId) {
        Objects.requireNonNull(principal, "principal must not be null");
        if (locationId == null) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "locationId is required");
        }
        assertAiAdmin(principal);
        LocationDirectoryPort.LocationInfo location = resolveAdministeredLocation(principal, locationId);
        return toView(location.tenantId(), location.locationId());
    }

    @Transactional
    public LocationFlagsView updateFlag(
            ScopeContext.ScopePrincipal principal,
            UUID locationId,
            String flag,
            boolean enabled
    ) {
        Objects.requireNonNull(principal, "principal must not be null");
        assertAiAdmin(principal);
        if (locationId == null) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "locationId is required");
        }
        if (flag == null || !ALLOWED_FLAGS.contains(flag.trim())) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "Unsupported AI feature flag");
        }
        String normalizedFlag = flag.trim();
        LocationDirectoryPort.LocationInfo location = resolveAdministeredLocation(principal, locationId);

        Instant now = Instant.now(clock);
        FeatureFlag entity = repository.findByTenantIdAndLocationIdAndFlag(
                        location.tenantId(), location.locationId(), normalizedFlag)
                .map(existing -> {
                    existing.update(enabled, principal.userId(), now);
                    return existing;
                })
                .orElseGet(() -> new FeatureFlag(
                        location.tenantId(), location.locationId(), normalizedFlag, enabled, principal.userId(), now
                ));
        repository.save(entity);

        auditPort.record(new AuditPort.AuditEntry(
                location.tenantId(),
                principal.userId(),
                "AI_FLAG_CHANGED",
                "SUCCESS",
                MDC.get(TraceIdFilter.MDC_TRACE_ID),
                Map.of(
                        "locationId", location.locationId().toString(),
                        "flag", normalizedFlag,
                        "enabled", enabled
                )
        ));

        return toView(location.tenantId(), location.locationId());
    }

    private LocationFlagsView toView(UUID tenantId, UUID locationId) {
        List<FeatureFlag> rows = repository.findByTenantIdAndLocationId(tenantId, locationId);
        Map<String, Boolean> flagMap = new LinkedHashMap<>();
        flagMap.put("ai.routing", false);
        flagMap.put("ai.recommendations", false);
        flagMap.put("ai.chat", false);

        for (FeatureFlag row : rows) {
            if (flagMap.containsKey(row.getFlag())) {
                flagMap.put(row.getFlag(), row.isEnabled());
            }
        }
        FeatureFlag latest = rows.stream()
                .max(Comparator.comparing(FeatureFlag::getChangedAt))
                .orElse(null);

        return new LocationFlagsView(
                locationId,
                Map.copyOf(flagMap),
                latest != null ? latest.getChangedBy() : null,
                latest != null ? latest.getChangedAt() : null
        );
    }

    private LocationDirectoryPort.LocationInfo resolveAdministeredLocation(
            ScopeContext.ScopePrincipal principal,
            UUID locationId
    ) {
        if (principal.isPlatformAdmin()) {
            return locationDirectory.findById(locationId)
                    .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Location not found"));
        }
        return locationDirectory.findByTenantAndId(principal.tenantId(), locationId)
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Location not found"));
    }

    private static void assertAiAdmin(ScopeContext.ScopePrincipal principal) {
        if (!principal.isPlatformAdmin() && !principal.isTenantAdmin()) {
            throw new ApiException(ErrorCode.FORBIDDEN, "AI_ADMIN permission required");
        }
    }

    public record LocationFlagsView(
            UUID locationId,
            Map<String, Boolean> flags,
            UUID changedBy,
            Instant changedAt
    ) {
    }
}
