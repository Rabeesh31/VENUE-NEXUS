package com.venuenexus.receipt.controller;

import com.venuenexus.receipt.api.ReceiptResponse;
import com.venuenexus.receipt.service.ReceiptService;
import com.venuenexus.session.service.CustomerSessionContext;
import com.venuenexus.session.service.CustomerSessionContext.CustomerSessionPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Customer receipt retrieval endpoints supporting active {@code typ=session} tokens and
 * post-payment read-only {@code typ=order_view} tokens.
 */
@RestController
@RequestMapping("/api/v1/customer/receipts")
public class CustomerReceiptController {

    private final ReceiptService receiptService;

    public CustomerReceiptController(ReceiptService receiptService) {
        this.receiptService = Objects.requireNonNull(receiptService, "receiptService must not be null");
    }

    @GetMapping
    public List<ReceiptResponse> listReceipts() {
        CustomerSessionPrincipal principal = CustomerSessionContext.require();
        return receiptService.listCustomerReceipts(principal.tenantId(), principal.sessionId());
    }

    @GetMapping("/{id}")
    public ReceiptResponse getReceipt(@PathVariable UUID id) {
        CustomerSessionPrincipal principal = CustomerSessionContext.require();
        return receiptService.getCustomerReceipt(principal.tenantId(), principal.sessionId(), id);
    }
}
