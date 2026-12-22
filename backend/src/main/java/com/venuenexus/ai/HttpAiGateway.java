package com.venuenexus.ai;

import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.config.NexusProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Objects;

/**
 * Disabled HTTP {@link AiGateway} skeleton for Sprint 3+ integration.
 * Makes zero network calls while {@code nexus.ai.provider != http} or
 * {@code nexus.ai.recommendations-enabled=false}; never logs API keys or PII.
 *
 * <p>No {@code ai-service} HTTP contract is finalized in Sprint 2 source documents,
 * so live outbound HTTP dispatch remains intentionally unimplemented here.
 */
@Component
@ConditionalOnProperty(prefix = "nexus.ai", name = "provider", havingValue = "http")
public class HttpAiGateway implements AiGateway {

    private final NexusProperties properties;

    public HttpAiGateway(NexusProperties properties) {
        this.properties = Objects.requireNonNull(properties, "properties must not be null");
    }

    @Override
    public AiRecommendationResult suggestMenuItems(AiRecommendationRequest request) {
        Objects.requireNonNull(request, "request must not be null");
        NexusProperties.AiProperties ai = properties.getAi();
        if (ai.getProvider() != NexusProperties.AiProviderMode.HTTP || !ai.isRecommendationsEnabled()) {
            throw new ApiException(
                    ErrorCode.AI_REQUEST_REJECTED,
                    "AI recommendations feature is disabled."
            );
        }
        if (ai.getBaseUrl() == null || ai.getBaseUrl().isBlank()) {
            throw new ApiException(
                    ErrorCode.AI_SERVICE_UNAVAILABLE,
                    "AI service endpoint is not configured."
            );
        }
        throw new ApiException(
                ErrorCode.AI_SERVICE_UNAVAILABLE,
                "AI service integration is deferred to Sprint 3."
        );
    }
}

