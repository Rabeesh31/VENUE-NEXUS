package com.venuenexus.settings.controller;

import com.venuenexus.security.ScopeContext;
import com.venuenexus.settings.service.LocationSettingsService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Staff endpoints for location operational settings ({@code SETTINGS_MANAGE}, TRD §5.6, Step 3.5).
 */
@RestController
@RequestMapping("/api/v1/staff/settings/location")
public class StaffLocationSettingsController {

    private final LocationSettingsService settingsService;

    public StaffLocationSettingsController(LocationSettingsService settingsService) {
        this.settingsService = settingsService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('SETTINGS_MANAGE')")
    public LocationSettingsService.LocationSettingView getSettings(@RequestParam UUID locationId) {
        return settingsService.getSettings(ScopeContext.require(), locationId);
    }

    @PutMapping
    @PreAuthorize("hasAuthority('SETTINGS_MANAGE')")
    public LocationSettingsService.LocationSettingView updateSettings(
            @Valid @RequestBody UpdateLocationSettingsRequest request
    ) {
        return settingsService.updateSettings(
                ScopeContext.require(),
                new LocationSettingsService.UpdateCommand(
                        request.locationId(),
                        Boolean.TRUE.equals(request.offlineSettlementEnabled()),
                        request.refundWindowDays(),
                        request.autoLogoutTrigger(),
                        request.orderCutoffRule(),
                        request.paymentMode()
                )
        );
    }

    public record UpdateLocationSettingsRequest(
            @NotNull(message = "locationId is required") UUID locationId,
            @NotNull(message = "offlineSettlementEnabled is required") Boolean offlineSettlementEnabled,
            @NotNull(message = "refundWindowDays is required") Integer refundWindowDays,
            @NotNull(message = "autoLogoutTrigger is required") String autoLogoutTrigger,
            @NotNull(message = "orderCutoffRule is required") String orderCutoffRule,
            String paymentMode
    ) {
    }
}
