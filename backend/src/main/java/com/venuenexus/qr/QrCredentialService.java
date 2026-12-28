package com.venuenexus.qr;

import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.common.filter.TraceIdFilter;
import com.venuenexus.common.security.service.SensitiveDataCryptoService;
import com.venuenexus.config.QrProperties;
import com.venuenexus.config.StorageProperties;
import com.venuenexus.identity.repository.AppUserRepository;
import com.venuenexus.platform.storage.ObjectStore;
import com.venuenexus.port.AuditPort;
import com.venuenexus.port.CustomerSessionPort;
import com.venuenexus.port.OutboxPort;
import com.venuenexus.port.ResourcePort;
import com.venuenexus.resource.entity.QrCredential;
import com.venuenexus.resource.entity.QrCredentialStatus;
import com.venuenexus.resource.repository.QrCredentialRepository;
import com.venuenexus.security.ScopeContext;
import com.venuenexus.security.StaffAccessPolicy;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Staff QR credential issuance, revocation, reissuance, printable A4 PNG/PDF sheet links,
 * and public QR token resolution with signed {@code scanContext} tokens.
 */
@Service
public class QrCredentialService {

    private static final Logger log = LoggerFactory.getLogger(QrCredentialService.class);
    private static final String AGGREGATE_TYPE = "qr_credential";

    private final QrCredentialRepository credentials;
    private final QrTokenGenerator tokens;
    private final ScanContextService scanContexts;
    private final QrSheetRenderer renderer;
    private final ResourcePort resources;
    private final StaffAccessPolicy staffAccessPolicy;
    private final CustomerSessionPort customerSessions;
    private final ObjectStore objectStore;
    private final SensitiveDataCryptoService cryptoService;
    private final AppUserRepository appUsers;
    private final AuditPort auditPort;
    private final OutboxPort outboxPort;
    private final JdbcTemplate jdbc;
    private final QrProperties qrProperties;
    private final StorageProperties storage;
    private final Clock clock;

    public QrCredentialService(
            QrCredentialRepository credentials,
            QrTokenGenerator tokens,
            ScanContextService scanContexts,
            QrSheetRenderer renderer,
            ResourcePort resources,
            StaffAccessPolicy staffAccessPolicy,
            CustomerSessionPort customerSessions,
            ObjectStore objectStore,
            SensitiveDataCryptoService cryptoService,
            AppUserRepository appUsers,
            AuditPort auditPort,
            OutboxPort outboxPort,
            JdbcTemplate jdbc,
            QrProperties qrProperties,
            StorageProperties storage,
            Clock clock
    ) {
        this.credentials = Objects.requireNonNull(credentials);
        this.tokens = Objects.requireNonNull(tokens);
        this.scanContexts = Objects.requireNonNull(scanContexts);
        this.renderer = Objects.requireNonNull(renderer);
        this.resources = Objects.requireNonNull(resources);
        this.staffAccessPolicy = Objects.requireNonNull(staffAccessPolicy);
        this.customerSessions = Objects.requireNonNull(customerSessions);
        this.objectStore = Objects.requireNonNull(objectStore);
        this.cryptoService = Objects.requireNonNull(cryptoService);
        this.appUsers = Objects.requireNonNull(appUsers);
        this.auditPort = Objects.requireNonNull(auditPort);
        this.outboxPort = Objects.requireNonNull(outboxPort);
        this.jdbc = Objects.requireNonNull(jdbc);
        this.qrProperties = Objects.requireNonNull(qrProperties);
        this.storage = Objects.requireNonNull(storage);
        this.clock = Objects.requireNonNull(clock);
    }

    @Transactional
    public QrResults.IssuedQr issue(UUID resourceId) {
        Objects.requireNonNull(resourceId, "resourceId must not be null");
        ScopeContext.ScopePrincipal principal = ScopeContext.require();
        ResourcePort.ResourceInfo resource = requireManageable(resourceId, principal);
        lockResource(resourceId);

        if (!activeCredentials(resource).isEmpty()) {
            throw new ApiException(ErrorCode.QR_ALREADY_ACTIVE);
        }
        return createCredentialAndSheets(resource, principal, "QR_ISSUED", "qr.issued");
    }

    @Transactional
    public QrResults.IssuedQr reissue(UUID resourceId) {
        Objects.requireNonNull(resourceId, "resourceId must not be null");
        ScopeContext.ScopePrincipal principal = ScopeContext.require();
        ResourcePort.ResourceInfo resource = requireManageable(resourceId, principal);
        lockResource(resourceId);

        List<QrCredential> previousActive = revokeActiveInternal(resource, principal, "Reissued").revokedCredentials();
        QrResults.IssuedQr issued = createCredentialAndSheets(resource, principal, "QR_REISSUED", "qr.reissued");

        if (!previousActive.isEmpty()) {
            for (QrCredential prev : previousActive) {
                prev.setReplacedByCredentialId(issued.qrCredentialId());
                credentials.save(prev);
            }
        }
        return issued;
    }

    @Transactional
    public QrResults.RevokeResult revoke(UUID resourceId) {
        Objects.requireNonNull(resourceId, "resourceId must not be null");
        ScopeContext.ScopePrincipal principal = ScopeContext.require();
        ResourcePort.ResourceInfo resource = requireManageable(resourceId, principal);
        lockResource(resourceId);

        RevocationBatch batch = revokeActiveInternal(resource, principal, "Revoked");
        return new QrResults.RevokeResult(!batch.revokedCredentials().isEmpty(), batch.sessionsRevoked());
    }

    @Transactional(readOnly = true)
    public QrResults.QrSheetLink sheetLink(UUID resourceId, QrSheetFormat format) {
        Objects.requireNonNull(resourceId, "resourceId must not be null");
        Objects.requireNonNull(format, "format must not be null");
        ScopeContext.ScopePrincipal principal = ScopeContext.require();
        ResourcePort.ResourceInfo resource = requireManageable(resourceId, principal);

        QrCredential active = activeCredentials(resource).stream()
                .max(Comparator.comparing(QrCredential::getIssuedAt))
                .orElseThrow(() -> new ApiException(ErrorCode.QR_NOT_FOUND));

        Duration ttl = Duration.ofMinutes(storage.getPresignTtlMinutes());
        String key = sheetKey(resource.tenantId(), resource.resourceId(), active.getId(), format);
        String url = objectStore.presignGet(storage.getQrSheetsBucket(), key, ttl);
        return new QrResults.QrSheetLink(url, format, ttl.toSeconds());
    }

    /**
     * Public QR resolve. Unknown and revoked tokens follow a uniform hash, lookup, resource read,
     * and HMAC-sign path before returning {@link ErrorCode#QR_INVALID}.
     */
    @Transactional(readOnly = true)
    public QrResults.ResolvedQr resolve(String qrToken) {
        String hash = hashTokenUniformly(qrToken);
        Optional<QrCredential> found = credentials.findByTokenHash(hash);

        boolean active = found.map(c -> c.getStatus() == QrCredentialStatus.ACTIVE).orElse(false);
        UUID tenantId = found.map(QrCredential::getTenantId).orElseGet(UUID::randomUUID);
        UUID resourceId = found.map(QrCredential::getResourceId).orElseGet(UUID::randomUUID);
        UUID credentialId = found.map(QrCredential::getId).orElseGet(UUID::randomUUID);

        Optional<ResourcePort.ResourceInfo> info = resources.find(tenantId, resourceId);
        UUID venueId = info.map(ResourcePort.ResourceInfo::venueId).orElseGet(UUID::randomUUID);
        String scanContext = scanContexts.issue(tenantId, venueId, resourceId, credentialId);

        if (!active || info.isEmpty()) {
            throw new ApiException(ErrorCode.QR_INVALID);
        }
        if (info.get().status() == ResourcePort.ResourceStatus.OUT_OF_SERVICE) {
            throw new ApiException(ErrorCode.RESOURCE_UNAVAILABLE);
        }
        return new QrResults.ResolvedQr(info.get().venueName(), info.get().name(), scanContext);
    }

    private ResourcePort.ResourceInfo requireManageable(UUID resourceId, ScopeContext.ScopePrincipal principal) {
        UUID tenantId = principal.tenantId();
        ResourcePort.ResourceInfo resource = resources.find(tenantId, resourceId)
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Resource not found"));
        staffAccessPolicy.assertCanManageQr(principal, resource.tenantId(), resource.venueId());
        return resource;
    }

    private void lockResource(UUID resourceId) {
        jdbc.queryForObject(
                "select count(*) from (select pg_advisory_xact_lock(hashtextextended(?, 0))) s",
                Long.class,
                "qr:" + resourceId);
    }

    private List<QrCredential> activeCredentials(ResourcePort.ResourceInfo resource) {
        return credentials.findAllByTenantIdAndResourceIdAndStatus(
                resource.tenantId(), resource.resourceId(), QrCredentialStatus.ACTIVE);
    }

    private QrResults.IssuedQr createCredentialAndSheets(
            ResourcePort.ResourceInfo resource,
            ScopeContext.ScopePrincipal principal,
            String auditEventType,
            String outboxEventType
    ) {
        String rawToken = tokens.newToken();
        String tokenHash = cryptoService.sha256Hex(rawToken);
        int nextVersion = credentials.findMaxVersionByTenantIdAndResourceId(resource.tenantId(), resource.resourceId()) + 1;
        OffsetDateTime issuedAt = OffsetDateTime.ofInstant(Instant.now(clock), ZoneOffset.UTC);
        UUID persistedIssuedBy = resolvePersistedAppUserId(principal.userId());

        QrCredential saved;
        try {
            saved = credentials.saveAndFlush(QrCredential.builder()
                    .tenantId(resource.tenantId())
                    .resourceId(resource.resourceId())
                    .tokenHash(tokenHash)
                    .version(nextVersion)
                    .status(QrCredentialStatus.ACTIVE)
                    .issuedByUserId(persistedIssuedBy)
                    .issuedAt(issuedAt)
                    .build());
        } catch (DataIntegrityViolationException ex) {
            throw new ApiException(ErrorCode.QR_ALREADY_ACTIVE, ErrorCode.QR_ALREADY_ACTIVE.getDefaultMessage(), ex);
        }

        String normalizedBase = trimTrailingSlash(qrProperties.getBaseUrl());
        String qrUrl = normalizedBase + "/t/" + rawToken;

        byte[] png = renderer.renderPng(resource.venueName(), resource.name(), qrUrl);
        byte[] pdf = renderer.pngToPdf(png);

        storeSheet(resource, saved.getId(), QrSheetFormat.PNG, png);
        storeSheet(resource, saved.getId(), QrSheetFormat.PDF, pdf);

        recordQrEvents(resource, saved, principal.userId(), auditEventType, outboxEventType);
        log.info("QR credential stored credentialId={} version={}", saved.getId(), saved.getVersion());
        return new QrResults.IssuedQr(saved.getId(), rawToken, qrUrl, saved.getIssuedAt().toInstant());
    }

    private void storeSheet(ResourcePort.ResourceInfo resource, UUID credentialId, QrSheetFormat format, byte[] content) {
        String key = sheetKey(resource.tenantId(), resource.resourceId(), credentialId, format);
        objectStore.put(
                storage.getQrSheetsBucket(),
                key,
                new ByteArrayInputStream(content),
                content.length,
                format.contentType());
    }

    private RevocationBatch revokeActiveInternal(
            ResourcePort.ResourceInfo resource,
            ScopeContext.ScopePrincipal principal,
            String reason
    ) {
        List<QrCredential> active = activeCredentials(resource);
        if (active.isEmpty()) {
            return new RevocationBatch(List.of(), 0);
        }

        int sessionsRevoked = 0;
        OffsetDateTime now = OffsetDateTime.ofInstant(Instant.now(clock), ZoneOffset.UTC);
        for (QrCredential credential : active) {
            credential.revoke(reason, null);
            credential.setUpdatedAt(now);
            credentials.saveAndFlush(credential);

            sessionsRevoked += customerSessions.revokeByQrCredential(resource.tenantId(), credential.getId());
            recordQrEvents(resource, credential, principal.userId(), "QR_REVOKED", "qr.revoked");
            log.info("QR credential revoked credentialId={}", credential.getId());
        }

        deleteSheetsAfterCommit(resource, active);
        return new RevocationBatch(active, sessionsRevoked);
    }

    private void deleteSheetsAfterCommit(ResourcePort.ResourceInfo resource, List<QrCredential> revoked) {
        if (revoked.isEmpty()) {
            return;
        }
        Runnable cleanup = () -> {
            for (QrCredential credential : revoked) {
                for (QrSheetFormat format : QrSheetFormat.values()) {
                    String key = sheetKey(resource.tenantId(), resource.resourceId(), credential.getId(), format);
                    try {
                        objectStore.delete(storage.getQrSheetsBucket(), key);
                    } catch (RuntimeException ex) {
                        log.warn("Could not delete revoked QR sheet credentialId={} format={}", credential.getId(), format);
                    }
                }
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    cleanup.run();
                }
            });
        } else {
            cleanup.run();
        }
    }

    private void recordQrEvents(
            ResourcePort.ResourceInfo resource,
            QrCredential credential,
            UUID actorId,
            String auditEventType,
            String outboxEventType
    ) {
        String traceId = TraceIdFilter.getCurrentTraceId();
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("qrCredentialId", credential.getId().toString());
        details.put("tenantId", resource.tenantId().toString());
        details.put("venueId", resource.venueId().toString());
        details.put("resourceId", resource.resourceId().toString());
        details.put("version", credential.getVersion());
        details.put("status", credential.getStatus().name());
        details.put("actorId", actorId.toString());

        auditPort.record(new AuditPort.AuditEntry(
                resource.tenantId(),
                actorId,
                auditEventType,
                "SUCCESS",
                traceId,
                details));

        outboxPort.append(new OutboxPort.OutboxEntry(
                resource.tenantId(),
                resource.venueId(),
                outboxEventType,
                AGGREGATE_TYPE,
                credential.getId().toString(),
                traceId,
                "STAFF",
                actorId.toString(),
                details));
    }

    private UUID resolvePersistedAppUserId(UUID userId) {
        return (userId != null && appUsers.existsById(userId)) ? userId : null;
    }

    private String hashTokenUniformly(String qrToken) {
        if (qrToken == null || qrToken.isBlank()) {
            try {
                byte[] digest = MessageDigest.getInstance("SHA-256").digest("".getBytes(StandardCharsets.UTF_8));
                return HexFormat.of().formatHex(digest);
            } catch (NoSuchAlgorithmException ex) {
                throw new IllegalStateException("SHA-256 unavailable", ex);
            }
        }
        return cryptoService.sha256Hex(qrToken);
    }

    private static String trimTrailingSlash(String baseUrl) {
        String trimmed = baseUrl.trim();
        return trimmed.endsWith("/") ? trimmed.substring(0, trimmed.length() - 1) : trimmed;
    }

    static String sheetKey(UUID tenantId, UUID resourceId, UUID credentialId, QrSheetFormat format) {
        return tenantId + "/" + resourceId + "/" + credentialId + "." + format.extension();
    }

    private record RevocationBatch(List<QrCredential> revokedCredentials, int sessionsRevoked) {
    }
}
