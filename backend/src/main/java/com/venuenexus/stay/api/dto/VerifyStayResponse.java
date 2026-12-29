package com.venuenexus.stay.api.dto;

import java.time.Instant;
import java.util.UUID;

public record VerifyStayResponse(
        UUID sessionId,
        String sessionToken,
        String sessionKind,
        String state,
        Instant idleExpiresAt,
        Instant absoluteExpiresAt
) {
    @Override
    public String toString() {
        return "VerifyStayResponse[sessionId=" + sessionId + ", sessionToken=<redacted>, sessionKind=" + sessionKind + "]";
    }
}
