package com.venuenexus.ai;

import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.config.NexusProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AiGatewayTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(NoOpAiGateway.class, HttpAiGateway.class)
            .withBean(NexusProperties.class, NexusProperties::new);

    @Test
    @DisplayName("Default configuration wires NoOpAiGateway and returns advisory-only disabled result")
    void defaultWiringUsesNoOpAiGateway() {
        contextRunner.run(ctx -> {
            assertThat(ctx).hasSingleBean(AiGateway.class);
            assertThat(ctx.getBean(AiGateway.class)).isInstanceOf(NoOpAiGateway.class);

            AiRecommendationResult result = ctx.getBean(AiGateway.class).suggestMenuItems(
                    new AiRecommendationRequest(UUID.randomUUID(), UUID.randomUUID(), List.of("Mains"), List.of("VEG"), 5)
            );
            assertThat(result.advisoryOnly()).isTrue();
            assertThat(result.aiUsed()).isFalse();
            assertThat(result.suggestedCategories()).isEmpty();
        });
    }

    @Test
    @DisplayName("HttpAiGateway makes no network calls and rejects calls while disabled")
    void httpAiGatewayRejectsWhenDisabled() {
        NexusProperties props = new NexusProperties();
        props.getAi().setProvider(NexusProperties.AiProviderMode.NONE);
        props.getAi().setRecommendationsEnabled(false);
        props.getAi().setApiKey("super-secret-ai-key-do-not-leak");

        HttpAiGateway gateway = new HttpAiGateway(props);
        AiRecommendationRequest req = new AiRecommendationRequest(UUID.randomUUID(), UUID.randomUUID(), List.of(), List.of(), 3);

        assertThatThrownBy(() -> gateway.suggestMenuItems(req))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getErrorCode()).isEqualTo(ErrorCode.AI_REQUEST_REJECTED);
                    assertThat(apiEx.getMessage()).doesNotContain("super-secret-ai-key");
                });
    }
}

