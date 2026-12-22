package com.venuenexus.ai;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Objects;

/**
 * Default Sprint 2 {@link AiGateway} implementation when {@code nexus.ai.provider=none}.
 */
@Component
@ConditionalOnProperty(prefix = "nexus.ai", name = "provider", havingValue = "none", matchIfMissing = true)
public class NoOpAiGateway implements AiGateway {

    @Override
    public AiRecommendationResult suggestMenuItems(AiRecommendationRequest request) {
        Objects.requireNonNull(request, "request must not be null");
        return AiRecommendationResult.disabled("AI_PROVIDER_NONE");
    }
}

