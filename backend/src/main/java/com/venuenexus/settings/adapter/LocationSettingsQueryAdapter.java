package com.venuenexus.settings.adapter;

import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.config.NexusSprint3Properties;
import com.venuenexus.port.LocationSettingsQueryPort;
import com.venuenexus.security.authz.TenantScopedGuard;
import com.venuenexus.security.context.ScopeContext;
import com.venuenexus.security.context.TenantContext;
import com.venuenexus.settings.entity.LocationSetting;
import com.venuenexus.settings.repository.LocationSettingRepository;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;
import java.util.UUID;

/**
 * Adapter implementing {@link LocationSettingsQueryPort} over {@link LocationSettingRepository}.
 */
@Component
public class LocationSettingsQueryAdapter implements LocationSettingsQueryPort {

    private final LocationSettingRepository locationSettingRepository;
    private final NexusSprint3Properties sprint3Properties;

    public LocationSettingsQueryAdapter(LocationSettingRepository locationSettingRepository) {
        this(locationSettingRepository, (NexusSprint3Properties) null);
    }

    @Autowired
    public LocationSettingsQueryAdapter(
            LocationSettingRepository locationSettingRepository,
            ObjectProvider<NexusSprint3Properties> propertiesProvider
    ) {
        this(
                locationSettingRepository,
                propertiesProvider != null ? propertiesProvider.getIfAvailable() : null
        );
    }

    public LocationSettingsQueryAdapter(
            LocationSettingRepository locationSettingRepository,
            NexusSprint3Properties sprint3Properties
    ) {
        this.locationSettingRepository = Objects.requireNonNull(
                locationSettingRepository, "locationSettingRepository must not be null");
        this.sprint3Properties = sprint3Properties;
    }

    @Override
    @Transactional(readOnly = true)
    public String getAutoLogoutTrigger(UUID tenantId, UUID locationId) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(locationId, "locationId must not be null");
        assertTenantAccess(tenantId);

        return locationSettingRepository.findByTenantIdAndIdLocationId(tenantId, locationId)
                .map(LocationSetting::getAutoLogoutTrigger)
                .map(Enum::name)
                .orElse(TRIGGER_TRANSACTION_COMPLETE);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isOfflineSettlementEnabled(UUID tenantId, UUID locationId) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(locationId, "locationId must not be null");
        assertTenantAccess(tenantId);

        boolean fallback = sprint3Properties != null && sprint3Properties.getPayment().isOfflineSettlementDefault();
        return locationSettingRepository.findByTenantIdAndIdLocationId(tenantId, locationId)
                .map(LocationSetting::isOfflineSettlementEnabled)
                .orElse(fallback);
    }

    @Override
    @Transactional(readOnly = true)
    public int getRefundWindowDays(UUID tenantId, UUID locationId) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(locationId, "locationId must not be null");
        assertTenantAccess(tenantId);

        int fallback = sprint3Properties != null ? sprint3Properties.getRefund().getDefaultWindowDays() : 7;
        return locationSettingRepository.findByTenantIdAndIdLocationId(tenantId, locationId)
                .map(LocationSetting::getRefundWindowDays)
                .orElse(fallback);
    }

    private static void assertTenantAccess(UUID tenantId) {
        if (TenantContext.currentTenantId().isPresent()) {
            TenantScopedGuard.assertSameTenant(tenantId);
            return;
        }
        if (ScopeContext.current().map(ScopeContext::isPlatformScoped).orElse(false)) {
            throw new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Resource not found");
        }
    }
}
