package com.venuenexus.payment.job;

import com.venuenexus.payment.service.PaymentService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Objects;

/**
 * Periodically expires stale {@code CREATED} and {@code PROCESSING} payment records
 * according to {@code nexus.payment.created-ttl-minutes} and {@code nexus.payment.checkout-timeout-minutes}.
 */
@Component
public class PaymentTimeoutJob {

    private final PaymentService paymentService;

    public PaymentTimeoutJob(PaymentService paymentService) {
        this.paymentService = Objects.requireNonNull(paymentService, "paymentService must not be null");
    }

    @Scheduled(fixedDelayString = "${nexus.payment.timeout-poll-ms:60000}")
    public void expireTimedOutPayments() {
        paymentService.expireStalePayments();
    }
}
