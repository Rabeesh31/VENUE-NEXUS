package com.venuenexus.payment.provider;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Deterministic in-memory payment provider for {@code local} and {@code test} profiles only.
 */
public class FakePaymentProvider implements PaymentProvider {

    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

    private final String secret;
    private final Clock clock;
    private final Map<String, ProviderOrder> orders = new ConcurrentHashMap<>();
    private final Map<String, ProviderPayment> payments = new ConcurrentHashMap<>();
    private final Map<String, LocalDate> paymentDates = new ConcurrentHashMap<>();
    private final Map<String, ProviderRefund> refunds = new ConcurrentHashMap<>();
    private final Map<String, ProviderRefund> refundsByKey = new ConcurrentHashMap<>();

    public FakePaymentProvider(String secret, Clock clock) {
        this.secret = (secret == null || secret.isBlank()) ? "fake-local-test-secret" : secret;
        this.clock = clock == null ? Clock.systemUTC() : clock;
    }

    @Override
    public ProviderOrder createOrder(long amountPaise, String receiptRef) {
        if (amountPaise <= 0) {
            throw new ProviderException("Amount must be positive", false);
        }
        ProviderOrder order = new ProviderOrder(id("order_"), amountPaise, "INR");
        orders.put(order.orderId(), order);
        return order;
    }

    /** Test helper: simulates customer completion in hosted checkout. */
    public ProviderPayment simulatePayment(String orderId, String status) {
        return simulatePayment(orderId, status, "upi");
    }

    /** Test helper: simulates customer completion with explicit payment method (upi/card). */
    public ProviderPayment simulatePayment(String orderId, String status, String method) {
        ProviderOrder order = orders.get(orderId);
        if (order == null) {
            throw new ProviderException("Unknown order", false);
        }
        ProviderPayment payment = new ProviderPayment(
                id("pay_"), orderId, status, order.amountPaise(), order.currency(), method);
        payments.put(payment.paymentId(), payment);
        paymentDates.put(payment.paymentId(), LocalDate.now(clock.withZone(ZONE)));
        return payment;
    }

    /** Test helper: registers an explicit provider payment snapshot for webhook/reconcile tests. */
    public void registerPayment(ProviderPayment payment, LocalDate date) {
        payments.put(payment.paymentId(), payment);
        paymentDates.put(payment.paymentId(), date != null ? date : LocalDate.now(clock.withZone(ZONE)));
    }

    /** Test helper: clears recorded orders, payments, and refunds between test cases. */
    public void reset() {
        orders.clear();
        payments.clear();
        paymentDates.clear();
        refunds.clear();
        refundsByKey.clear();
    }

    /** Test helper: computes hosted-checkout HMAC signature. */
    public String sign(String orderId, String paymentId) {
        return Signatures.hmacHex((orderId + "|" + paymentId).getBytes(StandardCharsets.UTF_8), secret);
    }

    @Override
    public boolean verifyCheckoutSignature(String orderId, String paymentId, String signature) {
        return orderId != null && paymentId != null && Signatures.matches(
                (orderId + "|" + paymentId).getBytes(StandardCharsets.UTF_8), secret, signature);
    }

    @Override
    public ProviderPayment fetchPayment(String paymentId) {
        ProviderPayment payment = payments.get(paymentId);
        if (payment == null) {
            throw new ProviderException("Unknown payment", false);
        }
        return payment;
    }

    @Override
    public synchronized ProviderRefund refund(String paymentId, long amountPaise, String idempotencyKey) {
        ProviderRefund previous = refundsByKey.get(idempotencyKey);
        if (previous != null) {
            if (!previous.paymentId().equals(paymentId) || previous.amountPaise() != amountPaise) {
                throw new ProviderException("Idempotency key reused for a different refund", false);
            }
            return previous;
        }
        ProviderPayment payment = fetchPayment(paymentId);
        long refunded = refunds.values().stream()
                .filter(r -> r.paymentId().equals(paymentId))
                .mapToLong(ProviderRefund::amountPaise)
                .sum();
        if (!"captured".equalsIgnoreCase(payment.status())
                || amountPaise <= 0
                || amountPaise > payment.amountPaise() - refunded) {
            throw new ProviderException("Refund not allowed", false);
        }
        ProviderRefund refund = new ProviderRefund(id("rfnd_"), paymentId, "processed", amountPaise);
        refunds.put(refund.refundId(), refund);
        refundsByKey.put(idempotencyKey, refund);
        return refund;
    }

    @Override
    public ProviderRefund fetchRefund(String refundId) {
        ProviderRefund refund = refunds.get(refundId);
        if (refund == null) {
            throw new ProviderException("Unknown refund", false);
        }
        return refund;
    }

    @Override
    public List<ProviderPayment> fetchPaymentsForDate(LocalDate date) {
        return payments.values().stream()
                .filter(p -> date.equals(paymentDates.get(p.paymentId())))
                .toList();
    }

    private static String id(String prefix) {
        return prefix + UUID.randomUUID().toString().replace("-", "").substring(0, 14);
    }
}
