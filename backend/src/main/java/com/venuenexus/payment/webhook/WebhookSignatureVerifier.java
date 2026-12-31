package com.venuenexus.payment.webhook;

import com.venuenexus.config.NexusSprint3Properties;
import com.venuenexus.payment.provider.Signatures;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Verifies {@code X-Razorpay-Signature} over raw request bytes before JSON parsing (TR-3-4).
 */
@Component
public class WebhookSignatureVerifier {

    private final String webhookSecret;

    public WebhookSignatureVerifier(String webhookSecret) {
        if (webhookSecret == null || webhookSecret.isBlank()) {
            throw new IllegalArgumentException("Webhook secret is required");
        }
        this.webhookSecret = webhookSecret;
    }

    @Autowired
    public WebhookSignatureVerifier(NexusSprint3Properties properties) {
        this.webhookSecret = properties != null ? properties.getPayment().getRazorpayWebhookSecret() : "";
    }

    public boolean isValid(byte[] rawBody, String signature) {
        if (webhookSecret == null || webhookSecret.isBlank()) {
            return false;
        }
        return Signatures.matches(rawBody, webhookSecret, signature);
    }
}
