package com.venuenexus.automation.repository;

import com.venuenexus.automation.entity.AutomationRun;
import com.venuenexus.common.repository.TenantScopedRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface AutomationRunRepository extends TenantScopedRepository<AutomationRun, UUID> {

    Optional<AutomationRun> findByTenantIdAndRuleIdAndSourceEventId(
            UUID tenantId, UUID ruleId, String sourceEventId);

    List<AutomationRun> findByTenantIdAndRuleIdOrderByRanAtDesc(UUID tenantId, UUID ruleId);
}
