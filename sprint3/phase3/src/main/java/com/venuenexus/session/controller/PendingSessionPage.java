package com.venuenexus.session.controller;

import java.util.List;

/**
 * Paginated response for {@code GET /api/v1/staff/sessions/pending}.
 */
public record PendingSessionPage(
        List<PendingSessionItem> items,
        int page,
        int size,
        long totalElements,
        int totalPages
) {
}
