package com.venuenexus.ticket.repository;

import com.venuenexus.common.repository.TenantScopedRepository;
import com.venuenexus.ticket.entity.TicketItem;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Tenant-scoped repository for {@link TicketItem} mappings.
 */
@Repository
public interface TicketItemRepository extends TenantScopedRepository<TicketItem, UUID> {

    List<TicketItem> findByTenantIdAndTicketId(UUID tenantId, UUID ticketId);

    List<TicketItem> findByTenantIdAndTicketIdIn(UUID tenantId, Collection<UUID> ticketIds);
}
