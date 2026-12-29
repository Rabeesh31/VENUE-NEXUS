package com.venuenexus.request.repository;

import com.venuenexus.common.repository.TenantScopedRepository;
import com.venuenexus.request.entity.RequestHistory;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface RequestHistoryRepository extends TenantScopedRepository<RequestHistory, UUID> {

    List<RequestHistory> findByTenantIdAndRequestIdOrderByCreatedAtAsc(UUID tenantId, UUID requestId);
}
