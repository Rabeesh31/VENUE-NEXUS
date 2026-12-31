package com.venuenexus.payment.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Razorpay REST API adapter over JDK {@link HttpClient}, restricted strictly to test mode
 * ({@code rzp_test_*}). Never logs raw HTTP bodies or credentials.
 */
public class RazorpayPaymentProvider implements PaymentProvider {

    private static final Pattern ID = Pattern.compile("[A-Za-z0-9_]{1,64}");
    private static final Pattern IDEMPOTENCY_KEY = Pattern.compile("[A-Za-z0-9_-]{10,64}");
    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private static final int PAGE = 100;

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final ObjectMapper json = new ObjectMapper();
    private final URI baseUrl;
    private final String keySecret;
    private final String authorization;

    public RazorpayPaymentProvider(URI baseUrl, String keyId, String keySecret) {
        if (baseUrl == null || keyId == null || !keyId.startsWith("rzp_test_")
                || keySecret == null || keySecret.isBlank()) {
            throw new IllegalArgumentException("Razorpay test credentials are required");
        }
        this.baseUrl = baseUrl;
        this.keySecret = keySecret;
        this.authorization = "Basic " + Base64.getEncoder()
                .encodeToString((keyId + ":" + keySecret).getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public ProviderOrder createOrder(long amountPaise, String receiptRef) {
        if (amountPaise <= 0) {
            throw new ProviderException("Amount must be positive", false);
        }
        JsonNode node = post("/v1/orders",
                Map.of("amount", amountPaise, "currency", "INR", "receipt", receiptRef), null);
        return new ProviderOrder(text(node, "id"), node.path("amount").asLong(), text(node, "currency"));
    }

    @Override
    public boolean verifyCheckoutSignature(String orderId, String paymentId, String signature) {
        return orderId != null && paymentId != null && Signatures.matches(
                (orderId + "|" + paymentId).getBytes(StandardCharsets.UTF_8), keySecret, signature);
    }

    @Override
    public ProviderPayment fetchPayment(String paymentId) {
        return payment(get("/v1/payments/" + safe(paymentId)));
    }

    @Override
    public ProviderRefund refund(String paymentId, long amountPaise, String idempotencyKey) {
        if (idempotencyKey == null || !IDEMPOTENCY_KEY.matcher(idempotencyKey).matches()) {
            throw new ProviderException("Refund idempotency key must be 10-64 safe characters", false);
        }
        return toRefund(post("/v1/payments/" + safe(paymentId) + "/refund",
                Map.of("amount", amountPaise), idempotencyKey));
    }

    @Override
    public ProviderRefund fetchRefund(String refundId) {
        return toRefund(get("/v1/refunds/" + safe(refundId)));
    }

    @Override
    public List<ProviderPayment> fetchPaymentsForDate(LocalDate date) {
        long from = date.atStartOfDay(ZONE).toEpochSecond();
        long to = date.plusDays(1).atStartOfDay(ZONE).toEpochSecond() - 1;
        List<ProviderPayment> result = new ArrayList<>();
        int count;
        do {
            JsonNode items = get("/v1/payments?from=" + from + "&to=" + to
                    + "&count=" + PAGE + "&skip=" + result.size()).path("items");
            count = items.size();
            items.forEach(item -> result.add(payment(item)));
        } while (count == PAGE);
        return result;
    }

    private static ProviderPayment payment(JsonNode node) {
        return new ProviderPayment(
                text(node, "id"),
                text(node, "order_id"),
                text(node, "status"),
                node.path("amount").asLong(),
                text(node, "currency"),
                text(node, "method")
        );
    }

    private static ProviderRefund toRefund(JsonNode node) {
        return new ProviderRefund(
                text(node, "id"),
                text(node, "payment_id"),
                text(node, "status"),
                node.path("amount").asLong()
        );
    }

    private static String text(JsonNode node, String field) {
        return node.hasNonNull(field) ? node.get(field).asText() : null;
    }

    private static String safe(String id) {
        if (id == null || !ID.matcher(id).matches()) {
            throw new ProviderException("Invalid provider id", false);
        }
        return id;
    }

    private JsonNode get(String path) {
        return send(request(path).GET());
    }

    private JsonNode post(String path, Map<String, ?> body, String idempotencyKey) {
        try {
            HttpRequest.Builder builder = request(path)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(json.writeValueAsBytes(body)));
            if (idempotencyKey != null) {
                builder.header("X-Refund-Idempotency", idempotencyKey);
            }
            return send(builder);
        } catch (IOException ex) {
            throw new ProviderException("Could not build provider request", false);
        }
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(baseUrl.resolve(path))
                .timeout(Duration.ofSeconds(10))
                .header("Authorization", authorization);
    }

    /** Response bodies are never logged or copied into errors: they can hold customer contact PII. */
    private JsonNode send(HttpRequest.Builder builder) {
        try {
            HttpResponse<byte[]> response = http.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());
            int status = response.statusCode();
            if (status / 100 != 2) {
                throw new ProviderException("Provider returned HTTP " + status,
                        status >= 500 || status == 429 || status == 409);
            }
            return json.readTree(response.body());
        } catch (IOException ex) {
            throw new ProviderException("Provider unreachable or unreadable", true);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ProviderException("Provider call interrupted", true);
        }
    }
}
