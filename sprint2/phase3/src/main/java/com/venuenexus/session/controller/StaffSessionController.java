package com.venuenexus.session.controller;

import com.venuenexus.security.ScopeContext;
import com.venuenexus.security.TenantContext;
import com.venuenexus.session.api.RejectReason;
import com.venuenexus.session.api.SessionService;
import com.venuenexus.session.api.SessionView;
import com.venuenexus.session.api.StaffActor;
import com.venuenexus.session.service.SessionServiceImpl;
import jakarta.validation.constraints.Min;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Staff session management endpoints ({@code /api/v1/staff/sessions/**}).
 * Delegates exclusively to {@link SessionService} / {@link SessionServiceImpl}.
 */
@Validated
@RestController
@RequestMapping("/api/v1/staff/sessions")
public class StaffSessionController {

    private final SessionService sessionService;
    private final SessionServiceImpl sessionServiceImpl;

    public StaffSessionController(SessionService sessionService, SessionServiceImpl sessionServiceImpl) {
        this.sessionService = sessionService;
        this.sessionServiceImpl = sessionServiceImpl;
    }

    @GetMapping("/pending")
    @PreAuthorize("hasAnyRole('TENANT_ADMIN','VENUE_MANAGER','SUPERVISOR','STAFF')")
    public PendingSessionPage listPending(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) int size
    ) {
        StaffActor actor = ScopeContext.require().toStaffActor();
        return sessionServiceImpl.listPending(actor, page, size);
    }

    @PostMapping("/{id}/confirm")
    @PreAuthorize("hasAnyRole('TENANT_ADMIN','VENUE_MANAGER','SUPERVISOR','STAFF')")
    public SessionView confirm(@PathVariable UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        StaffActor actor = ScopeContext.require().toStaffActor();
        return sessionService.confirm(tenantId, id, actor);
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAnyRole('TENANT_ADMIN','VENUE_MANAGER','SUPERVISOR','STAFF')")
    public SessionView reject(
            @PathVariable UUID id,
            @RequestBody(required = false) RejectSessionRequest request
    ) {
        UUID tenantId = TenantContext.requireTenantId();
        StaffActor actor = ScopeContext.require().toStaffActor();
        RejectReason reason = request != null ? request.reason() : null;
        return sessionService.reject(tenantId, id, actor, reason);
    }
}
