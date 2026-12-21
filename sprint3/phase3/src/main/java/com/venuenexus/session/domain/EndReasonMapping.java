package com.venuenexus.session.domain;

import com.venuenexus.session.api.EndReason;

/**
 * Single authoritative mapping from expiry/timeout triggers to frozen {@link EndReason} values (Assumption A1).
 */
public final class EndReasonMapping {

    private EndReasonMapping() {
    }

    public static EndReason forPendingConfirmationTimeout() {
        return EndReason.REVOKED;
    }

    public static EndReason forIdleTimeout() {
        return EndReason.IDLE;
    }

    public static EndReason forAbsoluteExpiry() {
        return EndReason.IDLE;
    }

    public static EndReason forResourceRevocation() {
        return EndReason.REVOKED;
    }
}
