package com.venuenexus.stay.service;

import com.venuenexus.common.error.ApiError;
import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.security.TenantContext;
import com.venuenexus.session.service.SessionService;
import com.venuenexus.stay.api.dto.VerifyStayResponse;
import com.venuenexus.stay.config.StayProperties;
import com.venuenexus.stay.entity.Stay;
import com.venuenexus.stay.entity.StayStatus;
import com.venuenexus.stay.repository.StayRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

/**
 * Verifies a hotel guest stay code atomically with {@code SELECT ... FOR UPDATE}
 * and {@code noRollbackFor = ApiException.class} so failed attempt counters and locks persist.
 */
@Service
public class StayVerificationService {

    private static final int MAX_ATTEMPTS = 3;

    private final ScanContextVerifier scanContextVerifier;
    private final StayRepository stayRepository;
    private final StayCodeService stayCodeService;
    private final SessionService sessionService;
    private final StayProperties stayProperties;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;

    public StayVerificationService(
            ScanContextVerifier scanContextVerifier,
            StayRepository stayRepository,
            StayCodeService stayCodeService,
            SessionService sessionService,
            StayProperties stayProperties,
            Clock clock,
            PlatformTransactionManager transactionManager
    ) {
        this.scanContextVerifier = scanContextVerifier;
        this.stayRepository = stayRepository;
        this.stayCodeService = stayCodeService;
        this.sessionService = sessionService;
        this.stayProperties = stayProperties;
        this.clock = clock;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public VerifyStayResponse verify(String scanContext, String stayCode) {
        ScanClaims claims = scanContextVerifier.verify(scanContext);
        TenantContext.set(claims.tid());
        com.venuenexus.security.context.TenantContext.setTenantId(claims.tid());
        try {
            Object outcome = transactionTemplate.execute(status -> {
                try {
                    return verifyInTransaction(claims, stayCode);
                } catch (ApiException ex) {
                    // Do not mark rollback-only: failed attempt counter and lock must persist
                    return ex;
                }
            });
            if (outcome instanceof ApiException ex) {
                throw ex;
            }
            return (VerifyStayResponse) outcome;
        } finally {
            TenantContext.clear();
            com.venuenexus.security.context.TenantContext.clear();
        }
    }

    protected VerifyStayResponse verifyInTransaction(ScanClaims claims, String stayCode) {
        OffsetDateTime now = OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);

        // 1. Find ACTIVE stay for (tid, rid) within check-in/out window
        Stay stay = stayRepository.findActiveForUpdate(claims.tid(), claims.rid(), StayStatus.ACTIVE)
                .filter(s -> !now.isBefore(s.getCheckInAt()) && !now.isAfter(s.getCheckOutAt()))
                .orElseThrow(() -> new ApiException(ErrorCode.STAY_NOT_ACTIVE));

        // 2. Check lock state before comparing code
        if (stay.getLockedUntil() != null) {
            if (stay.getLockedUntil().isAfter(now)) {
                throw new ApiException(ErrorCode.STAY_LOCKED);
            }
            stay.setLockedUntil(null);
            stay.setFailedAttempts(0);
        }

        // 3. Constant-time comparison; on failure increment and lock on 3rd attempt
        if (!stayCodeService.verify(stayCode, stay.getStayCodeHash())) {
            int attempts = stay.getFailedAttempts() + 1;
            stay.setFailedAttempts(attempts);
            if (attempts >= MAX_ATTEMPTS) {
                stay.setLockedUntil(now.plusMinutes(stayProperties.lockMinutes()));
                stayRepository.save(stay);
                throw new ApiException(ErrorCode.STAY_LOCKED);
            }
            stayRepository.save(stay);
            int remaining = MAX_ATTEMPTS - attempts;
            throw new ApiException(
                    ErrorCode.STAY_CODE_INVALID,
                    ErrorCode.STAY_CODE_INVALID.getDefaultMessage(),
                    List.of(new ApiError.FieldDetail("attemptsLeft", String.valueOf(remaining)))
            );
        }

        // 4. Correct code: reset counter and create STAY session (enforcing max 4 sessions)
        stay.setFailedAttempts(0);
        stay.setLockedUntil(null);
        stayRepository.save(stay);

        SessionService.IssuedStaySession issued = sessionService.createStaySession(stay);
        return new VerifyStayResponse(
                issued.session().getId(),
                issued.rawCredential(),
                issued.session().getSessionKind().name(),
                issued.session().getState().name(),
                issued.session().getIdleExpiresAt(),
                issued.session().getAbsoluteExpiresAt()
        );
    }
}
