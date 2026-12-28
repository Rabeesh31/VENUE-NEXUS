package com.venuenexus.qr.dto;

/**
 * Presigned QR print-sheet download response.
 */
public record QrSheetResponse(
        String url,
        String format,
        long expiresInSeconds
) {
}
