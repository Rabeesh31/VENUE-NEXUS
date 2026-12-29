package com.venuenexus.qr;

import java.util.UUID;

/**
 * Verified claims inside a signed {@code scanContext}. Internal only.
 */
public record ScanClaims(
        UUID tid,
        UUID vid,
        UUID rid,
        UUID qid,
        long expEpochSeconds
) {
}
