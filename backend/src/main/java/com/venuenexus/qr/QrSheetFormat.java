package com.venuenexus.qr;

import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import java.util.Locale;

/**
 * Supported downloadable QR print sheet formats.
 */
public enum QrSheetFormat {
    PNG("png", "image/png"),
    PDF("pdf", "application/pdf");

    private final String extension;
    private final String contentType;

    QrSheetFormat(String extension, String contentType) {
        this.extension = extension;
        this.contentType = contentType;
    }

    public String extension() {
        return extension;
    }

    public String contentType() {
        return contentType;
    }

    /**
     * Parses format query parameter; null or blank defaults to PDF.
     */
    public static QrSheetFormat parse(String value) {
        if (value == null || value.isBlank()) {
            return PDF;
        }
        return switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "png" -> PNG;
            case "pdf" -> PDF;
            default -> throw new ApiException(ErrorCode.VALIDATION_FAILED, "Unsupported QR sheet format");
        };
    }
}
