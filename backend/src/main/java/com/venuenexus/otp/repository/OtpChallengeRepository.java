package com.venuenexus.otp.repository;

import com.venuenexus.common.repository.TenantScopedRepository;
import com.venuenexus.otp.entity.OtpChallenge;
import com.venuenexus.otp.entity.OtpChallengeStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Tenant-scoped repository for {@link OtpChallenge} records.
 * Lookups use {@code mobileHash} and {@code tenantId} backed by {@code idx_otp_lookup}.
 */
@Repository
public interface OtpChallengeRepository extends TenantScopedRepository<OtpChallenge, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM OtpChallenge c WHERE c.tenantId = :tenantId AND c.id = :id")
    Optional<OtpChallenge> findByTenantIdAndIdForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /**
     * Pessimistic-write lookup for unauthenticated public OTP verification by random UUID challengeId.
     * Callers must subsequently bind QR credential and session operations to the loaded {@code tenantId}.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM OtpChallenge c WHERE c.id = :id")
    Optional<OtpChallenge> findByIdForUpdate(@Param("id") UUID id);

    Optional<OtpChallenge> findTopByTenantIdAndMobileHashOrderByCreatedAtDesc(UUID tenantId, String mobileHash);

    Optional<OtpChallenge> findByTenantIdAndIdAndStatus(UUID tenantId, UUID id, OtpChallengeStatus status);

    long countByTenantIdAndMobileHashAndCreatedAtAfter(UUID tenantId, String mobileHash, OffsetDateTime since);

    long countByTenantIdAndResourceIdAndCreatedAtAfter(UUID tenantId, UUID resourceId, OffsetDateTime since);

    List<OtpChallenge> findByTenantIdAndStatusAndExpiresAtBefore(UUID tenantId, OtpChallengeStatus status, OffsetDateTime cutoff);
}
