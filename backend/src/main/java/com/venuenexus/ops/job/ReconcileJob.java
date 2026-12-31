package com.venuenexus.ops.job;

import com.venuenexus.ops.service.ReconciliationService;
import com.venuenexus.venue.entity.Tenant;
import com.venuenexus.venue.repository.TenantRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Objects;

/**
 * Daily scheduled payment reconciliation job controlled by {@code nexus.reconcile.cron}.
 */
@Component
public class ReconcileJob {

    private static final Logger log = LoggerFactory.getLogger(ReconcileJob.class);
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    private final TenantRepository tenantRepository;
    private final ReconciliationService reconciliationService;
    private final Clock clock;

    public ReconcileJob(
            TenantRepository tenantRepository,
            ReconciliationService reconciliationService,
            Clock clock
    ) {
        this.tenantRepository = Objects.requireNonNull(tenantRepository);
        this.reconciliationService = Objects.requireNonNull(reconciliationService);
        this.clock = Objects.requireNonNull(clock);
    }

    @Scheduled(cron = "${nexus.reconcile.cron:0 0 2 * * *}", zone = "Asia/Kolkata")
    public void reconcileYesterday() {
        LocalDate yesterday = LocalDate.now(clock.withZone(IST)).minusDays(1);
        for (Tenant tenant : tenantRepository.findAll()) {
            try {
                reconciliationService.runForDate(tenant.getId(), yesterday, null);
            } catch (RuntimeException ex) {
                log.warn("Scheduled reconciliation failed safely [tenantId={}, date={}]: {}",
                        tenant.getId(), yesterday, ex.getClass().getSimpleName());
            }
        }
    }
}
