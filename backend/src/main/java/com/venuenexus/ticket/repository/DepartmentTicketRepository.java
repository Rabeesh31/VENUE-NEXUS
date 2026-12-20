package com.venuenexus.ticket.repository;

import com.venuenexus.common.repository.TenantScopedRepository;
import com.venuenexus.ticket.entity.DepartmentTicket;
import com.venuenexus.ticket.entity.TicketStatus;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Tenant-scoped repository for {@link DepartmentTicket} queue operations.
 */
@Repository
public interface DepartmentTicketRepository extends TenantScopedRepository<DepartmentTicket, UUID> {

    List<DepartmentTicket> findByTenantIdAndOrderIdOrderByCreatedAtAsc(UUID tenantId, UUID orderId);

    Optional<DepartmentTicket> findByTenantIdAndOrderIdAndDepartment(UUID tenantId, UUID orderId, String department);

    List<DepartmentTicket> findByTenantIdAndVenueIdAndDepartmentInAndStatusOrderByCreatedAtAsc(
            UUID tenantId, UUID venueId, Collection<String> departments, TicketStatus status);

    List<DepartmentTicket> findByTenantIdAndVenueIdAndDepartmentInAndStatusAndStatusChangedAtAfterOrderByStatusChangedAtDesc(
            UUID tenantId, UUID venueId, Collection<String> departments, TicketStatus status, OffsetDateTime since);

    List<DepartmentTicket> findByTenantIdAndVenueIdAndStatusAndCreatedAtBeforeOrderByCreatedAtAsc(
            UUID tenantId, UUID venueId, TicketStatus status, OffsetDateTime cutoff);
}
