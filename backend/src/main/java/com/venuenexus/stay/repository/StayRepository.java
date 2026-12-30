package com.venuenexus.stay.repository;

import com.venuenexus.common.repository.TenantScopedRepository;
import com.venuenexus.stay.entity.Stay;
import com.venuenexus.stay.entity.StayStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface StayRepository extends TenantScopedRepository<Stay, UUID> {

    Optional<Stay> findByTenantIdAndResourceIdAndStatus(UUID tenantId, UUID resourceId, StayStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Stay s WHERE s.tenantId = :tenantId AND s.resourceId = :resourceId AND s.status = :status")
    Optional<Stay> findActiveForUpdate(
            @Param("tenantId") UUID tenantId,
            @Param("resourceId") UUID resourceId,
            @Param("status") StayStatus status
    );

    List<Stay> findByTenantIdAndVenueIdAndStatusOrderByCreatedAtDesc(UUID tenantId, UUID venueId, StayStatus status);

    List<Stay> findByTenantIdAndStatusAndCheckOutAtBefore(UUID tenantId, StayStatus status, OffsetDateTime now);
}
