package com.venuenexus.receipt.controller;

import com.venuenexus.receipt.api.ReceiptResponse;
import com.venuenexus.receipt.service.ReceiptService;
import com.venuenexus.security.ScopeContext;
import com.venuenexus.security.context.CurrentStaff;
import com.venuenexus.security.context.TenantContext;
import com.venuenexus.session.api.StaffActor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Staff receipt management endpoints ({@code /api/v1/staff/receipts/**}).
 */
@RestController
@RequestMapping("/api/v1/staff/receipts")
public class StaffReceiptController {

    private final ReceiptService receiptService;

    public StaffReceiptController(ReceiptService receiptService) {
        this.receiptService = Objects.requireNonNull(receiptService, "receiptService must not be null");
    }

    @PostMapping("/{id}/resend")
    @PreAuthorize("hasAnyRole('TENANT_ADMIN','VENUE_MANAGER','SUPERVISOR','STAFF') or hasAuthority('PAYMENT_VIEW')")
    public ReceiptResponse resend(@PathVariable UUID id) {
        return receiptService.resendReceipt(resolveTenantId(), id, resolveActor());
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
