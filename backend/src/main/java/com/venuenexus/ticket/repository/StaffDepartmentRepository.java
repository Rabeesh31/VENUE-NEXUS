package com.venuenexus.ticket.repository;

import com.venuenexus.common.repository.TenantScopedRepository;
import com.venuenexus.ticket.entity.StaffDepartment;
import com.venuenexus.ticket.entity.StaffDepartmentId;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

/**
 * Tenant-scoped repository for {@link StaffDepartment} assignments.
 */
@Repository
public interface StaffDepartmentRepository extends TenantScopedRepository<StaffDepartment, StaffDepartmentId> {

    List<StaffDepartment> findByTenantIdAndIdUserId(UUID tenantId, UUID userId);

    List<StaffDepartment> findByTenantIdAndIdDepartment(UUID tenantId, String department);

    boolean existsByTenantIdAndIdUserIdAndIdDepartment(UUID tenantId, UUID userId, String department);

    void deleteByTenantIdAndIdUserId(UUID tenantId, UUID userId);
}
