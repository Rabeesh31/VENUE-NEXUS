package com.venuenexus.qr.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Public QR resolution request carrying the opaque token extracted from the scanned QR URL.
 */
public record QrResolveRequest(@NotBlank @Size(max = 128) String qrToken) {
    @Override
    public String toString() {
        return "QrResolveRequest[redacted]";
    }
}
