package com.venuenexus.settings.service;

import com.venuenexus.common.ApiException;
import com.venuenexus.common.ErrorCode;
import com.venuenexus.common.TraceIdFilter;
import com.venuenexus.config.NexusSprint3Properties;
import com.venuenexus.port.AuditPort;
import com.venuenexus.port.LocationDirectoryPort;
import com.venuenexus.port.LocationSettingsQueryPort;
import com.venuenexus.security.ScopeContext;
import com.venuenexus.security.StaffAccessPolicy;
import com.venuenexus.session.config.SessionProperties;
import com.venuenexus.settings.domain.LocationSetting;
import com.venuenexus.settings.repository.LocationSettingRepository;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Tenant- and venue-scoped location operational settings service ({@code SETTINGS_MANAGE}, TRD §5.6, Step 3.5).
 */
@Service
public class LocationSettingsService implements LocationSettingsQueryPort {

    public static final String PAYMENT_MODE_PAY_ANY_TIME = "PAY_ANY_TIME";
    public static final Set<String> ALLOWED_LOGOUT_TRIGGERS = Set.of(
            TRIGGER_TRANSACTION_COMPLETE,
            TRIGGER_ORDER_PLACED
    );
    public static final Set<String> ALLOWED_CUTOFF_RULES = Set.of("UNTIL_ACCEPTED");

    private final LocationSettingRepository repository;
    private final LocationDirectoryPort locationDirectory;
    private final StaffAccessPolicy staffAccessPolicy;
    private final AuditPort auditPort;
    private final NexusSprint3Properties sprint3Properties;
    private final SessionProperties sessionProperties;

    public LocationSettingsService(
            LocationSettingRepository repository,
            LocationDirectoryPort locationDirectory,
            StaffAccessPolicy staffAccessPolicy,
            AuditPort auditPort,
            NexusSprint3Properties sprint3Properties,
            SessionProperties sessionProperties
    ) {
        this.repository = Objects.requireNonNull(repository);
        this.locationDirectory = Objects.requireNonNull(locationDirectory);
        this.staffAccessPolicy = Objects.requireNonNull(staffAccessPolicy);
        this.auditPort = Objects.requireNonNull(auditPort);
        this.sprint3Properties = Objects.requireNonNull(sprint3Properties);
        this.sessionProperties = Objects.requireNonNull(sessionProperties);
    }

    @Override
    @Transactional(readOnly = true)
    public String getAutoLogoutTrigger(UUID tenantId, UUID locationId) {
        if (tenantId == null || locationId == null) {
            return TRIGGER_TRANSACTION_COMPLETE;
        }
        return repository.findByTenantIdAndLocationId(tenantId, locationId)
                .map(LocationSetting::getAutoLogoutTrigger)
                .orElseGet(() -> sessionProperties.getAutoLogoutTrigger() != null
                        ? sessionProperties.getAutoLogoutTrigger()
                        : TRIGGER_TRANSACTION_COMPLETE);
    }

    @Transactional(readOnly = true)
    public LocationSettingView getSettings(ScopeContext.ScopePrincipal principal, UUID locationId) {
        Objects.requireNonNull(principal, "principal must not be null");
        if (locationId == null) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "locationId is required");
        }
        assertScopedAccess(principal, locationId);

        return repository.findByTenantIdAndLocationId(principal.tenantId(), locationId)
                .map(LocationSettingsService::toView)
                .orElseGet(() -> new LocationSettingView(
                        locationId,
                        sprint3Properties.getPayment().isOfflineSettlementDefault(),
                        sprint3Properties.getRefund().getDefaultWindowDays(),
                        TRIGGER_TRANSACTION_COMPLETE,
                        "UNTIL_ACCEPTED",
                        PAYMENT_MODE_PAY_ANY_TIME
                ));
    }

    @Transactional
    public LocationSettingView updateSettings(
            ScopeContext.ScopePrincipal principal,
            UpdateCommand cmd
    ) {
        Objects.requireNonNull(principal, "principal must not be null");
        Objects.requireNonNull(cmd, "cmd must not be null");
        if (cmd.locationId() == null) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "locationId is required");
        }
        assertScopedAccess(principal, cmd.locationId());
        validateCommand(cmd);

        LocationSetting setting = repository.findByTenantIdAndLocationId(principal.tenantId(), cmd.locationId())
                .orElseGet(() -> new LocationSetting(principal.tenantId(), cmd.locationId()));

        String trigger = cmd.autoLogoutTrigger().trim();
        String cutoff = cmd.orderCutoffRule().trim();
        setting.update(
                cmd.offlineSettlementEnabled(),
                cmd.refundWindowDays(),
                trigger,
                cutoff
        );
        LocationSetting saved = repository.save(setting);

        auditPort.record(new AuditPort.AuditEntry(
                principal.tenantId(),
                principal.userId(),
                "SETTINGS_CHANGED",
                "SUCCESS",
                MDC.get(TraceIdFilter.MDC_TRACE_ID),
                Map.of(
                        "locationId", saved.getLocationId().toString(),
                        "offlineSettlementEnabled", saved.isOfflineSettlementEnabled(),
                        "refundWindowDays", saved.getRefundWindowDays(),
                        "autoLogoutTrigger", saved.getAutoLogoutTrigger(),
                        "orderCutoffRule", saved.getOrderCutoffRule()
                )
        ));

        return toView(saved);
    }

    private void assertScopedAccess(ScopeContext.ScopePrincipal principal, UUID locationId) {
        if (principal.tenantId() == null || principal.isPlatformAdmin()) {
            throw new ApiException(ErrorCode.FORBIDDEN, "Tenant-scoped staff principal required");
        }
        // Cross-tenant or nonexistent location -> 404 before venue role/scope check
        locationDirectory.findByTenantAndId(principal.tenantId(), locationId)
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Location not found"));
        staffAccessPolicy.assertVenueAllowed(principal.roles(), principal.venueIds(), locationId);
    }

    private static void validateCommand(UpdateCommand cmd) {
        if (cmd.refundWindowDays() == null || cmd.refundWindowDays() < 0 || cmd.refundWindowDays() > 90) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "refundWindowDays must be between 0 and 90");
        }
        if (cmd.autoLogoutTrigger() == null || !ALLOWED_LOGOUT_TRIGGERS.contains(cmd.autoLogoutTrigger().trim())) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "Unsupported autoLogoutTrigger value");
        }
        if (cmd.orderCutoffRule() == null || !ALLOWED_CUTOFF_RULES.contains(cmd.orderCutoffRule().trim())) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "Unsupported orderCutoffRule value");
        }
        if (cmd.paymentMode() != null && !PAYMENT_MODE_PAY_ANY_TIME.equals(cmd.paymentMode().trim())) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "paymentMode is read-only and must be PAY_ANY_TIME");
        }
    }

    private static LocationSettingView toView(LocationSetting entity) {
        return new LocationSettingView(
                entity.getLocationId(),
                entity.isOfflineSettlementEnabled(),
                entity.getRefundWindowDays(),
                entity.getAutoLogoutTrigger(),
                entity.getOrderCutoffRule(),
                entity.getPaymentMode()
        );
    }

    public record UpdateCommand(
            UUID locationId,
            boolean offlineSettlementEnabled,
            Integer refundWindowDays,
            String autoLogoutTrigger,
            String orderCutoffRule,
            String paymentMode
    ) {
    }

    public record LocationSettingView(
            UUID locationId,
            boolean offlineSettlementEnabled,
            int refundWindowDays,
            String autoLogoutTrigger,
            String orderCutoffRule,
            String paymentMode
    ) {
    }
}
