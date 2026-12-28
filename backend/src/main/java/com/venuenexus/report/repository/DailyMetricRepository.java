package com.venuenexus.report.repository;

import com.venuenexus.common.repository.TenantScopedRepository;
import com.venuenexus.report.entity.DailyMetric;
import com.venuenexus.report.entity.DailyMetricId;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Repository
public interface DailyMetricRepository extends TenantScopedRepository<DailyMetric, DailyMetricId> {

    List<DailyMetric> findByTenantIdAndIdVenueIdAndIdDayBetween(
            UUID tenantId, UUID venueId, LocalDate from, LocalDate to);
}
