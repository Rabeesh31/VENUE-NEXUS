package com.venuenexus.ops.api;

import com.venuenexus.ops.entity.ReconciliationStatus;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Staff response representing a daily reconciliation run and mismatch summary.
 */
public record ReconciliationRunResponse(
        UUID runId,
        UUID tenantId,
        LocalDate runDate,
        ReconciliationStatus status,
        int checkedCount,
        int mismatchCount,
        String detailsJson,
        Instant startedAt,
        Instant finishedAt
) {
}
