package com.venuenexus.session.controller;

import com.venuenexus.common.context.AuthContext;
import com.venuenexus.common.context.RequestContextResolver;
import com.venuenexus.session.api.RejectReason;
import com.venuenexus.session.api.PendingActivationView;
import com.venuenexus.session.service.SessionService;
import com.venuenexus.session.api.SessionView;
import com.venuenexus.session.api.StaffActor;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Set;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/staff/sessions")
public class StaffSessionController {

    private final SessionService sessions;
    private final RequestContextResolver contexts;

    public StaffSessionController(SessionService sessions, RequestContextResolver contexts) {
        this.sessions = sessions;
        this.contexts = contexts;
    }

    @GetMapping("/pending")
    public List<PendingActivationView> pending(
            @RequestParam("venueId") UUID venueId,
            HttpServletRequest request) {
        AuthContext context = contexts.resolveStaffContext(request);
        return sessions.listPendingActivations(context.tenantId(), venueId, actor(context));
    }

    @PostMapping("/{sessionId}/confirm")
    public SessionView confirm(@PathVariable UUID sessionId, HttpServletRequest request) {
        AuthContext context = contexts.resolveStaffContext(request);
        return sessions.confirm(context.tenantId(), sessionId, actor(context));
    }

    @PostMapping("/{sessionId}/reject")
    public SessionView reject(
            @PathVariable UUID sessionId,
            @RequestParam(defaultValue = "OTHER") RejectReason reason,
            HttpServletRequest request) {
        AuthContext context = contexts.resolveStaffContext(request);
        return sessions.reject(context.tenantId(), sessionId, actor(context), reason);
    }

    private static StaffActor actor(AuthContext context) {
        return new StaffActor(
                context.actorId(),
                context.tenantId(),
                context.allowedVenueIds(),
                Set.of(context.role()));
    }
}
