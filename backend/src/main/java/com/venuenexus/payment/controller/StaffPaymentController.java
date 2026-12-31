package com.venuenexus.payment.controller;

import com.venuenexus.payment.api.OfflineSettleRequest;
import com.venuenexus.payment.api.PaymentResponse;
import com.venuenexus.payment.api.StaffPaymentResponse;
import com.venuenexus.payment.service.PaymentService;
import com.venuenexus.security.ScopeContext;
import com.venuenexus.security.context.CurrentStaff;
import com.venuenexus.security.context.TenantContext;
import com.venuenexus.session.api.StaffActor;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Staff offline settlement and payment inspection/recovery endpoints.
 */
@Validated
@RestController
@RequestMapping("/api/v1/staff")
public class StaffPaymentController {

    private final PaymentService paymentService;

    public StaffPaymentController(PaymentService paymentService) {
        this.paymentService = Objects.requireNonNull(paymentService, "paymentService must not be null");
    }

    @PostMapping("/sessions/{id}/settle-offline")
    @PreAuthorize("hasAnyRole('TENANT_ADMIN','VENUE_MANAGER','SUPERVISOR') or hasAuthority('PAYMENT_SETTLE_OFFLINE')")
    public PaymentResponse settleOffline(
            @PathVariable UUID id,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody OfflineSettleRequest request
    ) {
        return paymentService.settleOffline(resolveTenantId(), id, resolveActor(), request, idempotencyKey);
    }

    @GetMapping("/payments/{id}")
    @PreAuthorize("hasAnyRole('TENANT_ADMIN','VENUE_MANAGER','SUPERVISOR') or hasAuthority('PAYMENT_VIEW')")
    public StaffPaymentResponse getPayment(@PathVariable UUID id) {
        return paymentService.getStaffPaymentDetail(resolveTenantId(), id, resolveActor());
    }

    @PostMapping("/payments/{id}/reverify")
    @PreAuthorize("hasAnyRole('TENANT_ADMIN','VENUE_MANAGER','SUPERVISOR') or hasAuthority('OPS_RECOVER')")
    public StaffPaymentResponse reverifyPayment(@PathVariable UUID id) {
        return paymentService.reverifyPayment(resolveTenantId(), id, resolveActor());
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
