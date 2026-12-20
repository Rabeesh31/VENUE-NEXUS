package com.venuenexus.port;

import java.util.Map;
import java.util.UUID;

/**
 * Port for appending tamper-evident audit entries in the active database transaction.
 * Replaced by the Sprint 1 AuditLogService adapter on merge.
 */
public interface AuditPort {

    void record(AuditEntry entry);

    record AuditEntry(
            UUID tenantId,
            UUID actorId,
            String eventType,
            String outcome,
            String traceId,
            Map<String, Object> details
    ) {
        public AuditEntry {
            details = details != null ? Map.copyOf(details) : Map.of();
        }
    }
}
