package com.venuenexus.automation.repository;

import com.venuenexus.automation.entity.AutomationRule;
import com.venuenexus.common.repository.TenantScopedRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface AutomationRuleRepository extends TenantScopedRepository<AutomationRule, UUID> {

    List<AutomationRule> findByTenantIdAndLocationIdAndTriggerEventAndEnabledTrue(
            UUID tenantId, UUID locationId, String triggerEvent);

    long countByTenantIdAndLocationIdAndEnabledTrue(UUID tenantId, UUID locationId);
}
