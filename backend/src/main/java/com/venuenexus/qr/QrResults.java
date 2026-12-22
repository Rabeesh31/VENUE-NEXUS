package com.venuenexus.qr;

import java.time.Instant;
import java.util.UUID;

/**
 * Domain result types for {@link QrCredentialService}.
 */
public final class QrResults {

    private QrResults() {
    }

    /**
     * The only object permitted to carry a raw QR token (on authorized staff issue/reissue).
     */
    public record IssuedQr(UUID qrCredentialId, String qrToken, String qrUrl, Instant issuedAt) {
        @Override
        public String toString() {
            return "IssuedQr[qrCredentialId=" + qrCredentialId + "]";
        }
    }

    public record ResolvedQr(String venueName, String resourceName, String scanContext) {
        @Override
        public String toString() {
            return "ResolvedQr[venueName=" + venueName + ", resourceName=" + resourceName + "]";
        }
    }

    public record RevokeResult(boolean revoked, int sessionsRevoked) {
    }

    public record QrSheetLink(String url, QrSheetFormat format, long expiresInSeconds) {
        @Override
        public String toString() {
            return "QrSheetLink[format=" + format + ", expiresInSeconds=" + expiresInSeconds + "]";
        }
    }
}
