package com.venuenexus.ai;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Minimised, tenant-scoped advisory input for {@link AiGateway}.
 * Must never contain QR tokens, OTPs, mobile numbers, JWTs, or payment secrets (CR-03).
 */
public record AiRecommendationRequest(
        UUID tenantId,
        UUID venueId,
        List<String> categoryHints,
        List<String> dietaryTags,
        int maxItems
) {
    public AiRecommendationRequest {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(venueId, "venueId must not be null");
        categoryHints = categoryHints == null ? List.of() : List.copyOf(categoryHints);
        dietaryTags = dietaryTags == null ? List.of() : List.copyOf(dietaryTags);
        if (maxItems < 1 || maxItems > 20) {
            throw new IllegalArgumentException("maxItems must be between 1 and 20");
        }
    }
}

