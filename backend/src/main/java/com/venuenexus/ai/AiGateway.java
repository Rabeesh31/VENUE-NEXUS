package com.venuenexus.ai;

/**
 * Advisory AI gateway abstraction (CR-03, Sprint 2 TRD TR-2-8).
 * Disabled by default in Sprint 2 ({@link NoOpAiGateway}).
 */
public interface AiGateway {

    AiRecommendationResult suggestMenuItems(AiRecommendationRequest request);
}

