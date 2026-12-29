package com.venuenexus.retention.repository;

import com.venuenexus.common.repository.TenantScopedRepository;
import com.venuenexus.retention.entity.RetentionSetting;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface RetentionSettingRepository extends TenantScopedRepository<RetentionSetting, UUID> {

    Optional<RetentionSetting> findByTenantId(UUID tenantId);

    @Override
    default Optional<RetentionSetting> findByTenantIdAndId(UUID tenantId, UUID id) {
        if (!tenantId.equals(id)) {
            return Optional.empty();
        }
        return findByTenantId(tenantId);
    }

    @Override
    default boolean existsByTenantIdAndId(UUID tenantId, UUID id) {
        return tenantId.equals(id) && findByTenantId(tenantId).isPresent();
    }
}
