package com.venuenexus.otp.service;

import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.common.filter.TraceIdFilter;
import com.venuenexus.common.security.service.SensitiveDataCryptoService;
import com.venuenexus.common.web.ClientContext;
import com.venuenexus.config.OtpProperties;
import com.venuenexus.otp.OtpRateLimiter;
import com.venuenexus.otp.OtpResults.OtpRequestResult;
import com.venuenexus.otp.OtpResults.OtpVerifyResult;
import com.venuenexus.otp.SendLimitKeys;
import com.venuenexus.otp.entity.OtpChallenge;
import com.venuenexus.otp.entity.OtpChallengeStatus;
import com.venuenexus.otp.repository.OtpChallengeRepository;
import com.venuenexus.platform.redis.RedisKeys;
import com.venuenexus.port.AuditPort;
import com.venuenexus.port.CustomerSessionPort;
import com.venuenexus.qr.ScanClaims;
import com.venuenexus.qr.ScanContextService;
import com.venuenexus.resource.entity.QrCredential;
import com.venuenexus.resource.entity.QrCredentialStatus;
import com.venuenexus.resource.repository.QrCredentialRepository;
import com.venuenexus.sms.SmsDeliveryException;
import com.venuenexus.sms.SmsMessageFactory;
import com.venuenexus.sms.SmsSender;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * OTP request and verification business logic.
 * Never logs raw mobile numbers, OTP values, or SMS provider secrets, and never holds a DB transaction
 * open while invoking the external SMS provider.
 */
@Service
public class OtpService {

    private static final Logger log = LoggerFactory.getLogger(OtpService.class);

    private final OtpChallengeRepository challenges;
    private final QrCredentialRepository qrCredentials;
    private final ScanContextService scanContexts;
    private final MobileNumberService mobileNumbers;
    private final SensitiveDataCryptoService cryptoService;
    private final OtpRateLimiter rateLimiter;
    private final SmsSender smsSender;
    private final SmsMessageFactory smsMessages;
    private final CustomerSessionPort customerSessions;
    private final AuditPort auditPort;
    private final OtpProperties props;
    private final Clock clock;
    private final MeterRegistry meterRegistry;
    private final TransactionTemplate tx;
    private final SecureRandom random = new SecureRandom();

    public OtpService(
            OtpChallengeRepository challenges,
            QrCredentialRepository qrCredentials,
            ScanContextService scanContexts,
            MobileNumberService mobileNumbers,
            SensitiveDataCryptoService cryptoService,
            OtpRateLimiter rateLimiter,
            SmsSender smsSender,
            SmsMessageFactory smsMessages,
            CustomerSessionPort customerSessions,
            AuditPort auditPort,
            OtpProperties props,
            Clock clock,
            ObjectProvider<MeterRegistry> meterRegistryProvider,
            PlatformTransactionManager transactionManager
    ) {
        this.challenges = Objects.requireNonNull(challenges);
        this.qrCredentials = Objects.requireNonNull(qrCredentials);
        this.scanContexts = Objects.requireNonNull(scanContexts);
        this.mobileNumbers = Objects.requireNonNull(mobileNumbers);
        this.cryptoService = Objects.requireNonNull(cryptoService);
        this.rateLimiter = Objects.requireNonNull(rateLimiter);
        this.smsSender = Objects.requireNonNull(smsSender);
        this.smsMessages = Objects.requireNonNull(smsMessages);
        this.customerSessions = Objects.requireNonNull(customerSessions);
        this.auditPort = Objects.requireNonNull(auditPort);
        this.props = Objects.requireNonNull(props);
        this.clock = Objects.requireNonNull(clock);
        this.meterRegistry = meterRegistryProvider.getIfAvailable();
        this.tx = new TransactionTemplate(transactionManager);
    }

    /**
     * Intentionally not {@code @Transactional}: persists the challenge first, then dispatches SMS
     * outside any DB transaction so HTTP timeouts do not tie up connection pool slots.
     */
    public OtpRequestResult request(String scanContext, String rawMobile, ClientContext client) {
        ScanClaims claims = scanContexts.verify(scanContext);
        String e164 = mobileNumbers.normalize(rawMobile);

        boolean activeQr = Boolean.TRUE.equals(tx.execute(status -> qrCredentials
                .findByTenantIdAndId(claims.tid(), claims.qid())
                .filter(q -> q.getStatus() == QrCredentialStatus.ACTIVE
                        && q.getResourceId().equals(claims.rid()))
                .isPresent()));
        if (!activeQr) {
            throw new ApiException(ErrorCode.SCAN_CONTEXT_INVALID);
        }

        String mobileHash = cryptoService.hashMobile(e164);
        String maskedMobile = cryptoService.maskMobile(e164);
        rateLimiter.acquireSend(new SendLimitKeys(
                claims.tid(),
                claims.vid(),
                claims.rid(),
                mobileHash,
                hashOrNull("ip:", client != null ? client.ip() : null),
                hashOrNull("dev:", client != null ? client.deviceId() : null)));

        String otp = generateOtp();
        String salt = cryptoService.generateSaltHex();
        String otpHash = cryptoService.hashOtp(otp, salt);
        byte[] mobileEnc = cryptoService.encryptMobile(e164);

        OffsetDateTime now = OffsetDateTime.ofInstant(Instant.now(clock), ZoneOffset.UTC);
        OffsetDateTime expiresAt = now.plusSeconds(props.getTtlSeconds());

        OtpChallenge savedChallenge = Objects.requireNonNull(tx.execute(status -> {
            OtpChallenge challenge = OtpChallenge.builder()
                    .tenantId(claims.tid())
                    .venueId(claims.vid())
                    .resourceId(claims.rid())
                    .qrCredentialId(claims.qid())
                    .mobileHash(mobileHash)
                    .mobileEnc(mobileEnc)
                    .otpHash(otpHash)
                    .salt(salt)
                    .channel("SMS")
                    .status(OtpChallengeStatus.SENT)
                    .attempts((short) 0)
                    .maxAttempts((short) props.getMaxAttempts())
                    .expiresAt(expiresAt)
                    .build();
            challenge.setCreatedAt(now);
            challenge.setUpdatedAt(now);
            OtpChallenge saved = challenges.save(challenge);
            recordAudit(saved, "OTP_REQUESTED", "SUCCESS", maskedMobile, Map.of("qrCredentialId", claims.qid().toString()));
            return saved;
        }));

        try {
            smsSender.send(smsMessages.otpMessage(e164, otp));
        } catch (SmsDeliveryException ex) {
            incrementMetric("otp_failed_total", "reason", "sms");
            tx.executeWithoutResult(status -> {
                OffsetDateTime failedAt = OffsetDateTime.ofInstant(Instant.now(clock), ZoneOffset.UTC);
                savedChallenge.markExpired(failedAt);
                challenges.save(savedChallenge);
                recordAudit(savedChallenge, "OTP_DELIVERY_FAILED", "FAILURE", maskedMobile, Map.of());
            });
            log.warn("OTP SMS delivery failed challengeId={}", savedChallenge.getId());
            throw new ApiException(ErrorCode.SMS_DELIVERY_FAILED);
        }

        incrementMetric("otp_sent_total");
        log.info("OTP challenge issued challengeId={}", savedChallenge.getId());
        return new OtpRequestResult(
                savedChallenge.getId(),
                maskedMobile,
                props.getResendCooldownSeconds(),
                props.getTtlSeconds());
    }

    /**
     * Persists failed attempt counters, expiry, and lockouts even when throwing {@link ApiException}.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public OtpVerifyResult verify(UUID challengeId, String otp) {
        Objects.requireNonNull(challengeId, "challengeId must not be null");
        OtpChallenge challenge = challenges.findByIdForUpdate(challengeId)
                .orElseThrow(() -> new ApiException(ErrorCode.OTP_INVALID));

        switch (challenge.getStatus()) {
            case VERIFIED -> throw new ApiException(ErrorCode.OTP_INVALID);
            case LOCKED -> {
                long remaining = rateLimiter.lockoutRemainingSeconds(
                        challenge.getTenantId(), challenge.getMobileHash(), challenge.getLockedUntil());
                throw new ApiException(ErrorCode.OTP_RATE_LIMITED, ErrorCode.OTP_RATE_LIMITED.getDefaultMessage(), null, remaining);
            }
            case EXPIRED -> throw new ApiException(ErrorCode.OTP_EXPIRED);
            case SENT -> { /* proceed */ }
        }

        OffsetDateTime now = OffsetDateTime.ofInstant(Instant.now(clock), ZoneOffset.UTC);
        if (!now.isBefore(challenge.getExpiresAt())) {
            challenge.markExpired(now);
            challenges.save(challenge);
            recordAudit(challenge, "OTP_EXPIRED", "FAILURE", null, Map.of());
            incrementMetric("otp_failed_total", "reason", "expired");
            throw new ApiException(ErrorCode.OTP_EXPIRED);
        }

        boolean match = otp != null && !otp.isBlank()
                && cryptoService.verifyOtpConstantTime(otp.trim(), challenge.getSalt(), challenge.getOtpHash());

        if (!match) {
            challenge.incrementAttempts();
            int maxAttempts = challenge.getMaxAttempts() > 0 ? challenge.getMaxAttempts() : props.getMaxAttempts();
            if (challenge.getAttempts() >= maxAttempts) {
                OffsetDateTime lockedUntil = now.plusMinutes(props.getLockoutMinutes());
                challenge.markLocked(lockedUntil, now);
                challenges.save(challenge);
                rateLimiter.lock(challenge.getTenantId(), challenge.getMobileHash());
                recordAudit(challenge, "OTP_LOCKED", "FAILURE", null, Map.of("attempts", (int) challenge.getAttempts()));
                incrementMetric("otp_locked_total");
                log.warn("OTP challenge locked challengeId={}", challenge.getId());
                throw new ApiException(
                        ErrorCode.OTP_RATE_LIMITED,
                        ErrorCode.OTP_RATE_LIMITED.getDefaultMessage(),
                        null,
                        props.getLockoutMinutes() * 60L);
            }
            challenges.save(challenge);
            int attemptsLeft = maxAttempts - challenge.getAttempts();
            recordAudit(challenge, "OTP_VERIFY_FAILED", "FAILURE", null, Map.of("attemptsLeft", attemptsLeft));
            incrementMetric("otp_failed_total", "reason", "wrong");
            throw new ApiException(
                    ErrorCode.OTP_INVALID,
                    ErrorCode.OTP_INVALID.getDefaultMessage(),
                    attemptsLeft,
                    null);
        }

        UUID qrCredentialId = challenge.getQrCredentialId();
        boolean qrActive = qrCredentialId != null && qrCredentials
                .findByTenantIdAndId(challenge.getTenantId(), qrCredentialId)
                .map(QrCredential::getStatus)
                .filter(status -> status == QrCredentialStatus.ACTIVE)
                .isPresent();
        if (!qrActive) {
            challenge.markExpired(now);
            challenges.save(challenge);
            recordAudit(challenge, "OTP_QR_REVOKED", "FAILURE", null, Map.of());
            throw new ApiException(ErrorCode.QR_INVALID);
        }

        String e164 = cryptoService.decryptMobile(challenge.getMobileEnc());
        String maskedMobile = cryptoService.maskMobile(e164);

        CustomerSessionPort.PendingSessionResult session = customerSessions.createPending(
                new CustomerSessionPort.CreateSessionCommand(
                        challenge.getTenantId(),
                        challenge.getVenueId(),
                        challenge.getResourceId(),
                        qrCredentialId,
                        challenge.getId(),
                        challenge.getMobileHash(),
                        challenge.getMobileEnc(),
                        maskedMobile));

        challenge.markVerified(now);
        challenges.save(challenge);
        recordAudit(challenge, "OTP_VERIFIED", "SUCCESS", maskedMobile,
                Map.of("sessionId", session.sessionId().toString()));
        incrementMetric("otp_verified_total");
        log.info("OTP challenge verified challengeId={} sessionId={}", challenge.getId(), session.sessionId());
        return new OtpVerifyResult(session.sessionState(), session.sessionCredential());
    }

    private String generateOtp() {
        int bound = 1;
        for (int i = 0; i < props.getLength(); i++) {
            bound *= 10;
        }
        return String.format("%0" + props.getLength() + "d", random.nextInt(bound));
    }

    private static String hashOrNull(String prefix, String value) {
        return (value == null || value.isBlank()) ? null : RedisKeys.sha256Hex(prefix + value.trim());
    }

    private void recordAudit(
            OtpChallenge challenge,
            String eventType,
            String outcome,
            String maskedMobile,
            Map<String, Object> extra
    ) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("challengeId", challenge.getId().toString());
        details.put("venueId", challenge.getVenueId().toString());
        details.put("resourceId", challenge.getResourceId().toString());
        if (maskedMobile != null) {
            details.put("mobileMasked", maskedMobile);
        }
        if (extra != null && !extra.isEmpty()) {
            details.putAll(extra);
        }
        auditPort.record(new AuditPort.AuditEntry(
                challenge.getTenantId(),
                null,
                eventType,
                outcome,
                TraceIdFilter.getCurrentTraceId(),
                details));
    }

    private void incrementMetric(String name, String... tags) {
        if (meterRegistry == null) {
            return;
        }
        Counter.builder(name).tags(tags).register(meterRegistry).increment();
    }
}
