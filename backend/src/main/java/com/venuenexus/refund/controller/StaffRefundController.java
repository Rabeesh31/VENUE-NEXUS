package com.venuenexus.refund.controller;

import com.venuenexus.refund.api.CreateRefundRequest;
import com.venuenexus.refund.api.RefundDecisionRequest;
import com.venuenexus.refund.api.RefundResponse;
import com.venuenexus.refund.entity.RefundStatus;
import com.venuenexus.refund.service.RefundService;
import com.venuenexus.security.ScopeContext;
import com.venuenexus.security.context.CurrentStaff;
import com.venuenexus.security.context.TenantContext;
import com.venuenexus.session.api.StaffActor;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.data.domain.Page;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Staff refund request, listing, approval, and rejection endpoints ({@code /api/v1/staff/refunds/**}).
 */
@Validated
@RestController
@RequestMapping("/api/v1/staff/refunds")
public class StaffRefundController {

    private final RefundService refundService;

    public StaffRefundController(RefundService refundService) {
        this.refundService = Objects.requireNonNull(refundService, "refundService must not be null");
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('TENANT_ADMIN','VENUE_MANAGER','SUPERVISOR','STAFF') or hasAuthority('REFUND_REQUEST')")
    public RefundResponse requestRefund(
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody CreateRefundRequest request
    ) {
        return refundService.requestRefund(resolveTenantId(), resolveActor(), request, idempotencyKey);
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('TENANT_ADMIN','VENUE_MANAGER','SUPERVISOR','STAFF') or hasAuthority('PAYMENT_VIEW') or hasAuthority('REFUND_REQUEST')")
    public Page<RefundResponse> listRefunds(
            @RequestParam(required = false) UUID venueId,
            @RequestParam(required = false) RefundStatus status,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size
    ) {
        return refundService.listRefunds(resolveTenantId(), resolveActor(), venueId, status, page, size);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('TENANT_ADMIN','VENUE_MANAGER','SUPERVISOR','STAFF') or hasAuthority('PAYMENT_VIEW') or hasAuthority('REFUND_REQUEST')")
    public RefundResponse getRefund(@PathVariable UUID id) {
        return refundService.getRefund(resolveTenantId(), id, resolveActor());
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAnyRole('TENANT_ADMIN','VENUE_MANAGER') or hasAuthority('REFUND_APPROVE')")
    public RefundResponse approve(
            @PathVariable UUID id,
            @Valid @RequestBody(required = false) RefundDecisionRequest decision
    ) {
        return refundService.approveRefund(resolveTenantId(), id, resolveActor(), decision);
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAnyRole('TENANT_ADMIN','VENUE_MANAGER') or hasAuthority('REFUND_APPROVE')")
    public RefundResponse reject(
            @PathVariable UUID id,
            @Valid @RequestBody(required = false) RefundDecisionRequest decision
    ) {
        return refundService.rejectRefund(resolveTenantId(), id, resolveActor(), decision);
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
