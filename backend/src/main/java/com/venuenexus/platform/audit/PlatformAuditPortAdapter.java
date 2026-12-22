package com.venuenexus.platform.audit;

import com.venuenexus.audit.model.AuditEvent;
import com.venuenexus.audit.model.AuditEventType;
import com.venuenexus.audit.service.AuditLogService;
import com.venuenexus.port.AuditPort;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Objects;

/**
 * Adapts journey-module audit entries to the existing serialized audit-chain service.
 */
@Component
public class PlatformAuditPortAdapter implements AuditPort {

    private final AuditLogService auditLogService;

    public PlatformAuditPortAdapter(AuditLogService auditLogService) {
        this.auditLogService = Objects.requireNonNull(auditLogService);
    }

    @Override
    public void record(AuditEntry entry) {
        Objects.requireNonNull(entry, "entry must not be null");
        AuditEventType eventType = AuditEventType.valueOf(entry.eventType());
        AuditEvent event = new AuditEvent(
                entry.tenantId(),
                entry.actorId(),
                eventType,
                entry.outcome(),
                entry.traceId(),
                null,
                entry.details(),
                Instant.now());
        auditLogService.record(event);
    }
}
