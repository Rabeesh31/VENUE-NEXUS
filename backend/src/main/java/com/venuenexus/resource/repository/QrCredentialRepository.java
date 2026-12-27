package com.venuenexus.resource.repository;

import com.venuenexus.common.repository.TenantScopedRepository;
import com.venuenexus.resource.entity.QrCredential;
import com.venuenexus.resource.entity.QrCredentialStatus;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Tenant-scoped repository for Sprint 2 {@link QrCredential} records.
 * Unscoped {@code findById} is omitted via {@link TenantScopedRepository}.
 */
@Repository
public interface QrCredentialRepository extends TenantScopedRepository<QrCredential, UUID> {

    <S extends QrCredential> S saveAndFlush(S entity);

    /**
     * Public QR resolution lookup: resolves an ACTIVE credential solely by its SHA-256 token hash.
     * Unknown and revoked tokens both return empty to preserve uniform response behavior.
     */
    @Query("SELECT q FROM QrCredential q WHERE q.tokenHash = :tokenHash AND q.status = com.venuenexus.resource.entity.QrCredentialStatus.ACTIVE")
    Optional<QrCredential> findActiveByTokenHash(@Param("tokenHash") String tokenHash);

    /**
     * Public QR resolution lookup returning any matching credential (ACTIVE or REVOKED) by SHA-256 token hash
     * so callers can execute a uniform path before rejecting revoked or unknown tokens identically.
     */
    @Query("SELECT q FROM QrCredential q WHERE q.tokenHash = :tokenHash")
    Optional<QrCredential> findByTokenHash(@Param("tokenHash") String tokenHash);

    Optional<QrCredential> findByTenantIdAndTokenHash(UUID tenantId, String tokenHash);

    Optional<QrCredential> findByTenantIdAndResourceIdAndStatus(UUID tenantId, UUID resourceId, QrCredentialStatus status);

    List<QrCredential> findAllByTenantIdAndResourceIdAndStatus(UUID tenantId, UUID resourceId, QrCredentialStatus status);

    @Query("SELECT q FROM QrCredential q WHERE q.tenantId = :tenantId AND q.resourceId = :resourceId AND q.status = com.venuenexus.resource.entity.QrCredentialStatus.ACTIVE")
    Optional<QrCredential> findActiveByTenantIdAndResourceId(@Param("tenantId") UUID tenantId, @Param("resourceId") UUID resourceId);

    List<QrCredential> findByTenantIdAndResourceIdOrderByVersionDesc(UUID tenantId, UUID resourceId);

    @Query("SELECT COALESCE(MAX(q.version), 0) FROM QrCredential q WHERE q.tenantId = :tenantId AND q.resourceId = :resourceId")
    int findMaxVersionByTenantIdAndResourceId(@Param("tenantId") UUID tenantId, @Param("resourceId") UUID resourceId);
}
