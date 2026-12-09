package com.venuenexus.session.controller;

import com.venuenexus.port.ResourcePort;
import com.venuenexus.session.api.SessionService;
import com.venuenexus.session.api.SessionState;
import com.venuenexus.session.api.SessionView;
import com.venuenexus.session.config.SessionProperties;
import com.venuenexus.session.service.CustomerSessionContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * Customer session status endpoint ({@code GET /api/v1/customer/session}).
 * Never accesses repositories directly.
 */
@RestController
@RequestMapping("/api/v1/customer/session")
public class CustomerSessionController {

    private final SessionService sessionService;
    private final ResourcePort resourcePort;
    private final SessionProperties properties;
    private final Clock clock;

    public CustomerSessionController(
            SessionService sessionService,
            ResourcePort resourcePort,
            SessionProperties properties,
            Clock clock
    ) {
        this.sessionService = sessionService;
        this.resourcePort = resourcePort;
        this.properties = properties;
        this.clock = clock;
    }

    @PostMapping("/end")
    public CustomerSessionStatusResponse endSession() {
        CustomerSessionContext.CustomerSessionPrincipal principal = CustomerSessionContext.require();
        SessionView closed = sessionService.endManual(principal.tenantId(), principal.sessionId());
        return CustomerSessionStatusResponse.closed(closed.endReason());
    }

    @GetMapping
    public CustomerSessionStatusResponse getStatus() {
        CustomerSessionContext.CustomerSessionPrincipal principal = CustomerSessionContext.require();

        if (principal.state() == SessionState.CLOSED) {
            return CustomerSessionStatusResponse.closed(principal.endReason());
        }

        String resourceName = resourcePort.find(principal.tenantId(), principal.resourceId())
                .map(ResourcePort.ResourceInfo::name)
                .orElse("Unknown");

        if (principal.state() == SessionState.PENDING_STAFF_CONFIRMATION) {
            return CustomerSessionStatusResponse.pending(resourceName);
        }

        Instant now = Instant.now(clock);
        Instant idleDeadline = principal.lastActivityAt()
                .plus(properties.getIdleTimeoutMinutes(), ChronoUnit.MINUTES);
        Instant effectiveDeadline = idleDeadline.isBefore(principal.expiresAt())
                ? idleDeadline
                : principal.expiresAt();
        long remainingSeconds = Math.max(0L, Duration.between(now, effectiveDeadline).toSeconds());
        return CustomerSessionStatusResponse.active(resourceName, remainingSeconds);
    }
}
