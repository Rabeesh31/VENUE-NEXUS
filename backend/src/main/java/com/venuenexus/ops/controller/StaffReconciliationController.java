package com.venuenexus.ops.controller;

import com.venuenexus.ops.api.ReconciliationRunResponse;
import com.venuenexus.ops.service.ReconciliationService;
import com.venuenexus.security.ScopeContext;
import com.venuenexus.security.context.CurrentStaff;
import com.venuenexus.security.context.TenantContext;
import com.venuenexus.session.api.StaffActor;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.data.domain.Page;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Staff reconciliation trigger and run-history endpoints ({@code /api/v1/staff/reconciliation/**}).
 */
@Validated
@RestController
@RequestMapping("/api/v1/staff/reconciliation")
public class StaffReconciliationController {

    private final ReconciliationService reconciliationService;

    public StaffReconciliationController(ReconciliationService reconciliationService) {
        this.reconciliationService = Objects.requireNonNull(reconciliationService, "reconciliationService must not be null");
    }

    @PostMapping("/run")
    @PreAuthorize("hasAnyRole('TENANT_ADMIN','VENUE_MANAGER','SUPERVISOR') or hasAuthority('OPS_RECOVER')")
    public ReconciliationRunResponse triggerRun(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date
    ) {
        return reconciliationService.runForDate(resolveTenantId(), date, resolveActor());
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('TENANT_ADMIN','VENUE_MANAGER','SUPERVISOR') or hasAuthority('OPS_VIEW')")
    public Page<ReconciliationRunResponse> listRuns(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size
    ) {
        return reconciliationService.listRuns(resolveTenantId(), page, size);
    }

    private static UUID resolveTenantId() {
        return ScopeContext.get()
                .map(ScopeContext.ScopePrincipal::tenantId)
                .filter(Objects::nonNull)
                .orElseGet(TenantContext::requireTenantId);
    }

    private static StaffActor resolveActor() {
        var legacyScope = ScopeContext.get();
        if (legacyScope.isPresent()) {
            return StaffActor.from(legacyScope.get());
        }
        CurrentStaff staff = CurrentStaff.require();
        Set<UUID> venueIds = staff.locationId() != null ? Set.of(staff.locationId()) : Set.of();
        return new StaffActor(staff.userId(), staff.tenantId(), venueIds, Set.of(staff.role().name()));
    }
}
