package com.venuenexus.request.repository;

import com.venuenexus.common.repository.TenantScopedRepository;
import com.venuenexus.request.entity.RequestStatus;
import com.venuenexus.request.entity.ServiceRequest;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ServiceRequestRepository extends TenantScopedRepository<ServiceRequest, UUID> {

    Optional<ServiceRequest> findByTenantIdAndSessionIdAndIdempotencyKey(
            UUID tenantId, UUID sessionId, String idempotencyKey);

    List<ServiceRequest> findByTenantIdAndStayIdOrderByCreatedAtDesc(UUID tenantId, UUID stayId);

    List<ServiceRequest> findByTenantIdAndVenueIdAndStatusInOrderByDueAtAsc(
            UUID tenantId, UUID venueId, Collection<RequestStatus> statuses);

    List<ServiceRequest> findByTenantIdAndStatusInAndDueAtBeforeAndSlaBreachedAtIsNull(
            UUID tenantId, Collection<RequestStatus> statuses, OffsetDateTime now);
}
