package com.venuenexus.standalone;

import com.venuenexus.port.OpsDataQueryPort;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Stand-in {@link OpsDataQueryPort} returning zeroed metrics and empty attention list when
 * teammate tables (V011-V014) are absent.
 */
public class StandInOpsDataQueryPort implements OpsDataQueryPort {

    @Override
    public LiveVenueMetrics fetchLiveMetrics(
            UUID tenantId,
            UUID venueId,
            Instant todayStartUtc,
            Instant todayEndUtc,
            int lateAfterMinutes
    ) {
        return LiveVenueMetrics.empty();
    }

    @Override
    public List<AttentionItem> fetchAttentionItems(UUID tenantId, UUID venueId, Instant now) {
        return List.of();
    }
}
