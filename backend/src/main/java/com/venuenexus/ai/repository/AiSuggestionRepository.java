package com.venuenexus.ai.repository;

import com.venuenexus.ai.entity.AiSuggestion;
import com.venuenexus.ai.entity.AiSuggestionFeature;
import com.venuenexus.common.repository.TenantScopedRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Tenant-scoped repository for advisory {@link AiSuggestion} records.
 */
@Repository
public interface AiSuggestionRepository extends TenantScopedRepository<AiSuggestion, UUID> {

    List<AiSuggestion> findByTenantIdAndVenueIdAndFeatureAndSubjectIdOrderByCreatedAtDesc(
            UUID tenantId, UUID venueId, AiSuggestionFeature feature, UUID subjectId);

    Optional<AiSuggestion> findTopByTenantIdAndSubjectIdAndFeatureOrderByCreatedAtDesc(
            UUID tenantId, UUID subjectId, AiSuggestionFeature feature);
}
