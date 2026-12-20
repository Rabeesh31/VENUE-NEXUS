package com.venuenexus.receipt.repository;

import com.venuenexus.common.repository.TenantScopedRepository;
import com.venuenexus.receipt.entity.Receipt;
import com.venuenexus.receipt.entity.ReceiptKind;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Tenant-scoped repository for {@link Receipt} metadata.
 */
@Repository
public interface ReceiptRepository extends TenantScopedRepository<Receipt, UUID> {

    Optional<Receipt> findByTenantIdAndReceiptNo(UUID tenantId, String receiptNo);

    List<Receipt> findByTenantIdAndSessionIdOrderByIssuedAtDesc(UUID tenantId, UUID sessionId);

    Optional<Receipt> findByTenantIdAndPaymentIdAndKind(UUID tenantId, UUID paymentId, ReceiptKind kind);

    Optional<Receipt> findByTenantIdAndRefundIdAndKind(UUID tenantId, UUID refundId, ReceiptKind kind);
}
