package com.venuenexus.payment.controller;

import com.venuenexus.payment.api.BillResponse;
import com.venuenexus.payment.api.ConfirmPaymentRequest;
import com.venuenexus.payment.api.PaymentResponse;
import com.venuenexus.payment.service.PaymentService;
import com.venuenexus.session.service.CustomerSessionContext;
import com.venuenexus.session.service.CustomerSessionContext.CustomerSessionPrincipal;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Objects;
import java.util.UUID;

/**
 * Customer bill calculation and online checkout lifecycle endpoints ({@code /api/v1/customer/**}).
 */
@RestController
@RequestMapping("/api/v1/customer")
public class CustomerPaymentController {

    private final PaymentService paymentService;

    public CustomerPaymentController(PaymentService paymentService) {
        this.paymentService = Objects.requireNonNull(paymentService, "paymentService must not be null");
    }

    @GetMapping("/bill")
    public BillResponse getBill() {
        CustomerSessionPrincipal principal = CustomerSessionContext.require();
        return paymentService.getBill(principal.tenantId(), principal.venueId(), principal.sessionId());
    }

    @PostMapping("/payments")
    public PaymentResponse createPayment(@RequestHeader("Idempotency-Key") String idempotencyKey) {
        CustomerSessionPrincipal principal = CustomerSessionContext.require();
        return paymentService.createPayment(
                principal.tenantId(),
                principal.venueId(),
                principal.sessionId(),
                idempotencyKey
        );
    }

    @PostMapping("/payments/{id}/checkout-started")
    public PaymentResponse checkoutStarted(@PathVariable UUID id) {
        CustomerSessionPrincipal principal = CustomerSessionContext.require();
        return paymentService.checkoutStarted(
                principal.tenantId(),
                principal.venueId(),
                principal.sessionId(),
                id
        );
    }

    @PostMapping("/payments/{id}/cancel")
    public PaymentResponse cancelPayment(@PathVariable UUID id) {
        CustomerSessionPrincipal principal = CustomerSessionContext.require();
        return paymentService.cancelPayment(
                principal.tenantId(),
                principal.venueId(),
                principal.sessionId(),
                id
        );
    }

    @PostMapping("/payments/{id}/confirm")
    public PaymentResponse confirmPayment(
            @PathVariable UUID id,
            @Valid @RequestBody ConfirmPaymentRequest request
    ) {
        CustomerSessionPrincipal principal = CustomerSessionContext.require();
        return paymentService.confirmPayment(
                principal.tenantId(),
                principal.venueId(),
                principal.sessionId(),
                id,
                request
        );
    }

    @GetMapping("/payments/{id}")
    public PaymentResponse getPayment(@PathVariable UUID id) {
        CustomerSessionPrincipal principal = CustomerSessionContext.require();
        return paymentService.getPayment(principal.tenantId(), principal.sessionId(), id);
    }
}
