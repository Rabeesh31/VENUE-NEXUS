package com.venuenexus.report.repository;

import com.venuenexus.common.repository.TenantScopedRepository;
import com.venuenexus.report.entity.MetricEventApplied;
import com.venuenexus.report.entity.MetricEventAppliedId;
import org.springframework.stereotype.Repository;

@Repository
public interface MetricEventAppliedRepository extends TenantScopedRepository<MetricEventApplied, MetricEventAppliedId> {
}
