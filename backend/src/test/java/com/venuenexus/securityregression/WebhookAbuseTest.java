package com.venuenexus.securityregression;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

@Disabled("Not run: payment webhook controller and order-view routes are not in standalone phase3.")
class WebhookAbuseTest {

    @Test
    void forgedReplayedAndOversizedWebhooksAreRejected() {
        // Wire and enable after merging into the full backend with webhook ingress.
    }
}
