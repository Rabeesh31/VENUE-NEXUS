package com.venuenexus.sms;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.venuenexus.config.SmsProperties;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Generic HTTP JSON SMS vendor adapter activated when {@code nexus.sms.provider=provider}.
 * Uses bounded timeouts and {@code maxRetries} (on network/5xx failures) without logging PII or credentials.
 */
@Component
@ConditionalOnProperty(prefix = "nexus.sms", name = "provider", havingValue = "provider", matchIfMissing = true)
public class ProviderSmsSender implements SmsSender {

    private static final Logger log = LoggerFactory.getLogger(ProviderSmsSender.class);

    private final SmsProperties props;
    private final ObjectMapper mapper;
    private final HttpClient client;

    public ProviderSmsSender(SmsProperties props, ObjectMapper mapper) {
        this.props = Objects.requireNonNull(props);
        this.mapper = Objects.requireNonNull(mapper);
        if (props.getApiUrl() == null || props.getApiUrl().isBlank()) {
            throw new IllegalStateException("NEXUS_SMS_API_URL (nexus.sms.api-url) must be configured when provider=provider");
        }
        this.client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(props.getTimeoutSeconds()))
                .build();
    }

    @Override
    public void send(SmsMessage message) {
        String payload = buildPayload(message);
        int maxAttempts = 1 + Math.max(0, props.getMaxRetries());

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(props.getApiUrl().trim()))
                        .timeout(Duration.ofSeconds(props.getTimeoutSeconds()))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(payload));
                if (props.getApiKey() != null && !props.getApiKey().isBlank()) {
                    request.header("Authorization", "Bearer " + props.getApiKey().trim());
                }

                HttpResponse<Void> response = client.send(request.build(), HttpResponse.BodyHandlers.discarding());
                int status = response.statusCode();
                if (status >= 200 && status < 300) {
                    return;
                }
                log.warn("SMS provider rejected request attempt={} status={}", attempt, status);
                if (status < 500) {
                    break;
                }
            } catch (IOException ex) {
                log.warn("SMS provider transport failure attempt={} errorType={}", attempt, ex.getClass().getSimpleName());
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new SmsDeliveryException("SMS sending interrupted");
            }
        }
        throw new SmsDeliveryException("SMS provider did not accept the message");
    }

    private String buildPayload(SmsMessage message) {
        Map<String, String> body = new LinkedHashMap<>();
        body.put("to", message.toE164());
        body.put("message", message.body());
        body.put("senderId", props.getSenderId() != null ? props.getSenderId() : "");
        body.put("dltTemplateId", message.dltTemplateId() != null ? message.dltTemplateId() : "");
        try {
            return mapper.writeValueAsString(body);
        } catch (JsonProcessingException ex) {
            throw new SmsDeliveryException("Could not serialize SMS request");
        }
    }
}
