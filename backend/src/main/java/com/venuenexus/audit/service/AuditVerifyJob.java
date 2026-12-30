package com.venuenexus.audit.service;

import com.venuenexus.security.rls.TenantJobRunner;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Nightly audit hash-chain verifier (default 04:00 UTC).
 * Checks each tenant chain in its own transaction/context plus the platform chain.
 * One failure never stops the remaining chains. Exposes {@code audit_chain_broken} gauge.
 */
@Component
public class AuditVerifyJob {

    private static final Logger log = LoggerFactory.getLogger(AuditVerifyJob.class);

    private final AuditLogService auditLogService;
    private final TenantJobRunner tenantJobRunner;
    private final AtomicInteger brokenChains = new AtomicInteger(0);

    public AuditVerifyJob(
            AuditLogService auditLogService,
            TenantJobRunner tenantJobRunner,
            MeterRegistry meterRegistry
    ) {
        this.auditLogService = auditLogService;
        this.tenantJobRunner = tenantJobRunner;
        Gauge.builder("audit_chain_broken", brokenChains, AtomicInteger::get)
                .description("Number of broken audit hash chains detected during verification")
                .register(meterRegistry);
    }

    @Scheduled(cron = "${nexus.audit.verify-cron:0 0 4 * * *}")
    public int verifyAllChains() {
        int broken = 0;

        // 1. Platform chain
        try {
            AuditLogService.VerifyResult platformResult = tenantJobRunner.runAsPlatform(() -> auditLogService.verify(null));
            if (!"OK".equals(platformResult.status())) {
                broken++;
                log.error("Audit chain BROKEN for platform at seq={}", platformResult.firstBrokenSequence());
            }
        } catch (Exception ex) {
            broken++;
            log.error("Audit verification failed for platform chain: {}", ex.getMessage());
        }

        // 2. Per-tenant chains
        Set<UUID> tenantIds = auditLogService.knownTenantIds();
        for (UUID tenantId : tenantIds) {
            try {
                AuditLogService.VerifyResult result = tenantJobRunner.runInTenant(tenantId, () -> auditLogService.verify(tenantId));
                if (!"OK".equals(result.status())) {
                    broken++;
                    log.error("Audit chain BROKEN for tenant={} at seq={}", tenantId, result.firstBrokenSequence());
                }
            } catch (Exception ex) {
                broken++;
                log.error("Audit verification failed for tenant={}: {}", tenantId, ex.getMessage());
            }
        }

        brokenChains.set(broken);
        return broken;
    }

    public int getBrokenChainCount() {
        return brokenChains.get();
    }
}
