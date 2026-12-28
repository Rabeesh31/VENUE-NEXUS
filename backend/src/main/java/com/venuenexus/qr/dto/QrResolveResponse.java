package com.venuenexus.qr.dto;

/**
 * Public QR resolution response returning display names and an opaque signed {@code scanContext}.
 */
public record QrResolveResponse(
        String venueName,
        String resourceName,
        String scanContext
) {
}
