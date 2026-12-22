package com.venuenexus.qr.dto;

/**
 * Staff QR revocation response reporting whether an active credential was revoked and
 * how many open customer sessions were terminated.
 */
public record RevokeQrResponse(
        boolean revoked,
        int sessionsRevoked
) {
}
