package com.venuenexus.qr.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * Response carrying the one-time raw QR token on authorized staff issue or reissue.
 */
public record IssueQrResponse(
        UUID qrCredentialId,
        String qrToken,
        String qrUrl,
        Instant issuedAt
) {
    @Override
    public String toString() {
        return "IssueQrResponse[qrCredentialId=" + qrCredentialId + "]";
    }
}
