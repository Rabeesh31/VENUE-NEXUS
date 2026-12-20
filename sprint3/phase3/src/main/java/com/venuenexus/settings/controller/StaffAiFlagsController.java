package com.venuenexus.settings.controller;

import com.venuenexus.security.ScopeContext;
import com.venuenexus.settings.service.AiFlagsService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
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
 * Staff endpoints for advisory AI feature flags ({@code AI_ADMIN}, TRD §5.7, Step 3.5).
 */
@RestController
@RequestMapping("/api/v1/staff/ai/flags")
public class StaffAiFlagsController {

    private final AiFlagsService aiFlagsService;

    public StaffAiFlagsController(AiFlagsService aiFlagsService) {
        this.aiFlagsService = aiFlagsService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('AI_ADMIN')")
    public Object getFlags(@RequestParam(required = false) UUID locationId) {
        ScopeContext.ScopePrincipal principal = ScopeContext.require();
        if (locationId != null) {
            return aiFlagsService.getFlagsForLocation(principal, locationId);
        }
        return aiFlagsService.listFlags(principal, null);
    }

    @PutMapping
    @PreAuthorize("hasAuthority('AI_ADMIN')")
    public AiFlagsService.LocationFlagsView updateFlag(@Valid @RequestBody UpdateAiFlagRequest request) {
        ScopeContext.ScopePrincipal principal = ScopeContext.require();
        return aiFlagsService.updateFlag(
                principal,
                request.locationId(),
                request.flag(),
                Boolean.TRUE.equals(request.enabled())
        );
    }

    public record UpdateAiFlagRequest(
            @NotNull(message = "locationId is required") UUID locationId,
            @NotBlank(message = "flag is required") String flag,
            @NotNull(message = "enabled is required") Boolean enabled
    ) {
    }
}
