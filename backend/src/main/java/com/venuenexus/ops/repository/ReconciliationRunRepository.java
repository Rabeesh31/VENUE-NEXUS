package com.venuenexus.ops.repository;

import com.venuenexus.common.repository.TenantScopedRepository;
import com.venuenexus.ops.entity.ReconciliationRun;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

/**
 * Tenant-scoped repository for {@link ReconciliationRun} logs.
 */
@Repository
public interface ReconciliationRunRepository extends TenantScopedRepository<ReconciliationRun, UUID> {

    Optional<ReconciliationRun> findByTenantIdAndRunDate(UUID tenantId, LocalDate runDate);

    Page<ReconciliationRun> findByTenantIdOrderByRunDateDesc(UUID tenantId, Pageable pageable);
}
