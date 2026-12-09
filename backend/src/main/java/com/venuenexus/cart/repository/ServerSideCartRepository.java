package com.venuenexus.cart.repository;

import com.venuenexus.cart.entity.ServerSideCart;
import com.venuenexus.common.repository.TenantScopedRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/**
 * Tenant-scoped repository for {@link ServerSideCart}.
 */
@Repository
public interface ServerSideCartRepository extends TenantScopedRepository<ServerSideCart, UUID> {

    Optional<ServerSideCart> findByTenantIdAndSessionId(UUID tenantId, UUID sessionId);

    @Query("""
        SELECT DISTINCT c FROM ServerSideCart c
        LEFT JOIN FETCH c.items i
        LEFT JOIN FETCH i.menuItem
        WHERE c.tenantId = :tenantId AND c.sessionId = :sessionId
        """)
    Optional<ServerSideCart> findDetailedByTenantIdAndSessionId(@Param("tenantId") UUID tenantId,
                                                                @Param("sessionId") UUID sessionId);

    void deleteByTenantIdAndSessionId(UUID tenantId, UUID sessionId);
}
