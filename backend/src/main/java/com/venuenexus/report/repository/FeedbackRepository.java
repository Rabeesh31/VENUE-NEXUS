package com.venuenexus.report.repository;

import com.venuenexus.common.repository.TenantScopedRepository;
import com.venuenexus.report.entity.Feedback;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface FeedbackRepository extends TenantScopedRepository<Feedback, UUID> {

    Optional<Feedback> findByTenantIdAndSessionId(UUID tenantId, UUID sessionId);
}
