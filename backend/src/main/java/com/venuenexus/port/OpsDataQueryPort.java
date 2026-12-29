package com.venuenexus.port;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Query port aggregating foreign-module metrics (orders, tickets, payments, refunds, reconciliation)
 * for {@code GET /api/v1/staff/ops/live} and {@code GET /api/v1/staff/ops/attention}.
 *
 * <p>Implemented by integrated order/payment/ticket/reconciliation modules once merged.
 */
public interface OpsDataQueryPort {

    LiveVenueMetrics fetchLiveMetrics(
            UUID tenantId,
            UUID venueId,
            Instant todayStartUtc,
            Instant todayEndUtc,
            int lateAfterMinutes
    );

    List<AttentionItem> fetchAttentionItems(UUID tenantId, UUID venueId, Instant now);

    record LiveVenueMetrics(
            Map<String, Long> ordersByStatus,
            long lateTickets,
            long unpaidTotalPaise,
            long paidTodayPaise,
            long failedPaymentsToday,
            long refundsAwaitingApproval,
            long paymentsNeedingReview
    ) {
        public static LiveVenueMetrics empty() {
            return new LiveVenueMetrics(Map.of(), 0L, 0L, 0L, 0L, 0L, 0L);
        }
    }

    record AttentionItem(
            String category,
            UUID targetId,
            String summary,
            Instant detectedAt,
            List<String> allowedActions
    ) {
    }
}
