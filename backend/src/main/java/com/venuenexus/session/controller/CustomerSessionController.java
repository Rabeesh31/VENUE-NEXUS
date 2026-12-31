package com.venuenexus.session.controller;

import com.venuenexus.common.context.AuthContext;
import com.venuenexus.common.context.RequestContextResolver;
import com.venuenexus.session.service.SessionService;
import com.venuenexus.session.api.SessionView;
import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.port.ResourcePort;
import com.venuenexus.session.api.EndReason;
import com.venuenexus.session.api.SessionState;
import com.venuenexus.session.config.SessionProperties;
import com.venuenexus.session.service.CustomerSessionContext;
import com.venuenexus.session.service.OrderViewTokenService;
import com.venuenexus.session.service.RedisSessionRevocationService;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/customer/session")
public class CustomerSessionController {

    private final SessionService sessions;
    private final RequestContextResolver contexts;
    private final ResourcePort resources;
    private final SessionProperties properties;
    private final OrderViewTokenService orderViewTokens;
    private final RedisSessionRevocationService revocations;
    private final Clock clock;

    public CustomerSessionController(
            SessionService sessions,
            RequestContextResolver contexts,
            ResourcePort resources,
            SessionProperties properties,
            OrderViewTokenService orderViewTokens,
            RedisSessionRevocationService revocations,
            Clock clock) {
        this.sessions = sessions;
        this.contexts = contexts;
        this.resources = resources;
        this.properties = properties;
        this.orderViewTokens = orderViewTokens;
        this.revocations = revocations;
        this.clock = clock;
    }

    @GetMapping
    public CustomerSessionStatusResponse status() {
        CustomerSessionContext.CustomerSessionPrincipal customer = CustomerSessionContext.require();
        if (customer.state() == SessionState.CLOSED) {
            if (customer.endReason() == EndReason.PAID
                    && customer.endedAt() != null
                    && revocations.getRevocationState(customer.sessionId())
                            == RedisSessionRevocationService.RevocationState.PAID_HANDOFF) {
                String token = orderViewTokens.issueForClosedSession(
                        customer.sessionId(), customer.tenantId(), customer.endedAt());
                return CustomerSessionStatusResponse.closedPaid(token);
            }
            return CustomerSessionStatusResponse.closed(customer.endReason());
        }

        String resourceName = resources.find(customer.tenantId(), customer.resourceId())
                .map(ResourcePort.ResourceInfo::name)
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Session resource not found"));
        if (customer.state() == SessionState.PENDING_STAFF_CONFIRMATION) {
            return CustomerSessionStatusResponse.pending(resourceName);
        }
        if (customer.state() != SessionState.ACTIVE || customer.lastActivityAt() == null) {
            throw new ApiException(ErrorCode.SESSION_NOT_ACTIVE, "Session is not active");
        }
        Instant idleDeadline = customer.lastActivityAt()
                .plus(Duration.ofMinutes(properties.getIdleTimeoutMinutes()));
        long secondsRemaining = Math.max(0, Duration.between(clock.instant(), idleDeadline).getSeconds());
        return CustomerSessionStatusResponse.active(resourceName, secondsRemaining);
    }

    @PostMapping("/end")
    public SessionView end(HttpServletRequest request) {
        AuthContext context = contexts.resolveCustomerContext(request);
        return sessions.endManual(context.tenantId(), context.sessionId());
    }
}
