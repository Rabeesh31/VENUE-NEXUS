package com.venuenexus.ai;

import java.util.List;

/**
 * Advisory-only AI output contract. Never governs access control, pricing, payment, or order state.
 */
public record AiRecommendationResult(
        boolean advisoryOnly,
        boolean aiUsed,
        List<String> suggestedCategories,
        String statusReason
) {
    public static AiRecommendationResult disabled(String reason) {
        return new AiRecommendationResult(true, false, List.of(), reason);
    }
}

