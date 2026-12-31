package com.venuenexus.receipt.repository;

import com.venuenexus.common.repository.TenantScopedRepository;
import com.venuenexus.receipt.entity.ReceiptCounter;
import com.venuenexus.receipt.entity.ReceiptCounterId;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Tenant-scoped repository for gap-free daily {@link ReceiptCounter} sequences.
 */
@Repository
public interface ReceiptCounterRepository extends TenantScopedRepository<ReceiptCounter, ReceiptCounterId> {

    @Query(value = """
        INSERT INTO receipt_counter (tenant_id, venue_id, receipt_date, last_seq)
        VALUES (:tenantId, :venueId, :day, 1)
        ON CONFLICT (tenant_id, venue_id, receipt_date)
        DO UPDATE SET last_seq = receipt_counter.last_seq + 1
        RETURNING last_seq
        """, nativeQuery = true)
    int incrementAndGetNextSeq(@Param("tenantId") UUID tenantId,
                               @Param("venueId") UUID venueId,
                               @Param("day") LocalDate day);
}
