package com.venuenexus.session.controller;

import com.venuenexus.common.context.AuthContext;
import com.venuenexus.common.context.RequestContextResolver;
import com.venuenexus.session.api.CustomerSessionDetails;
import com.venuenexus.session.api.SessionView;
import com.venuenexus.session.service.SessionService;
import org.springframework.web.bind.annotation.GetMapping;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/customer/session")
public class CustomerSessionController {

    private final SessionService sessions;
    private final RequestContextResolver contexts;

    public CustomerSessionController(
            SessionService sessions,
            RequestContextResolver contexts) {
        this.sessions = sessions;
        this.contexts = contexts;
    }

    @GetMapping
    public CustomerSessionDetails view(HttpServletRequest request) {
        AuthContext context = contexts.resolveCustomerContext(request);
        return sessions.findCustomerSession(context.tenantId(), context.sessionId())
                .orElseThrow(() -> new com.venuenexus.common.error.ApiException(
                        com.venuenexus.common.error.ErrorCode.SESSION_EXPIRED,
                        "Customer session is not available."));
    }

    @PostMapping("/end")
    public SessionView end(HttpServletRequest request) {
        AuthContext context = contexts.resolveCustomerContext(request);
        return sessions.endManual(context.tenantId(), context.sessionId());
    }
}
