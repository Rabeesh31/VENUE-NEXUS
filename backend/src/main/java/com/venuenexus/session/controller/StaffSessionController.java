package com.venuenexus.session.controller;

import com.venuenexus.common.context.AuthContext;
import com.venuenexus.common.context.RequestContextResolver;
import com.venuenexus.session.api.RejectReason;
import com.venuenexus.session.service.SessionService;
import com.venuenexus.session.api.SessionView;
import com.venuenexus.session.api.StaffActor;
import com.venuenexus.session.api.PendingSessionPage;
import jakarta.servlet.http.HttpServletRequest;
import java.util.HashSet;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Set;
import java.util.UUID;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.Authentication;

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
    public PendingSessionPage pending(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            HttpServletRequest request) {
        AuthContext context = contexts.resolveStaffContext(request);
        return sessions.listPending(actor(context), page, size);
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

    @PostMapping("/{sessionId}/close")
    public SessionView close(
            @PathVariable UUID sessionId,
            @RequestBody ReasonRequest body,
            HttpServletRequest request) {
        AuthContext context = contexts.resolveStaffContext(request);
        return sessions.closeBySupervisor(context.tenantId(), sessionId, actor(context), body.reason());
    }

    @PostMapping("/{sessionId}/order-view/revoke")
    public RevocationResult revokeOrderView(
            @PathVariable UUID sessionId,
            @RequestBody ReasonRequest body,
            HttpServletRequest request) {
        AuthContext context = contexts.resolveStaffContext(request);
        sessions.revokeOrderViewToken(context.tenantId(), sessionId, actor(context), body.reason());
        return new RevocationResult(true);
    }

    private static StaffActor actor(AuthContext context) {
        Set<String> roles = new HashSet<>();
        if (context.role() != null) {
            roles.add(context.role());
        }
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null) {
            authentication.getAuthorities().forEach(authority -> roles.add(authority.getAuthority()));
        }
        return new StaffActor(
                context.actorId(),
                context.tenantId(),
                context.allowedVenueIds(),
                roles);
    }

    public record ReasonRequest(String reason) {}

    public record RevocationResult(boolean revoked) {}
}
