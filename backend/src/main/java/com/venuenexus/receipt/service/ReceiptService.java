package com.venuenexus.receipt.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.venuenexus.audit.model.AuditEvent;
import com.venuenexus.audit.model.AuditEventType;
import com.venuenexus.audit.service.AuditLogService;
import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.common.filter.TraceIdFilter;
import com.venuenexus.common.util.MoneyUtils;
import com.venuenexus.config.NexusSprint3Properties;
import com.venuenexus.payment.entity.Payment;
import com.venuenexus.payment.port.PaymentDataPort;
import com.venuenexus.platform.entity.OutboxEvent;
import com.venuenexus.platform.metrics.NexusMetrics;
import com.venuenexus.platform.repository.OutboxEventRepository;
import com.venuenexus.platform.storage.ObjectStore;
import com.venuenexus.port.OrderBillingQueryPort;
import com.venuenexus.port.OrderBillingQueryPort.ReceiptLineItem;
import com.venuenexus.port.ReceiptIssuancePort;
import com.venuenexus.receipt.api.ReceiptResponse;
import com.venuenexus.receipt.entity.Receipt;
import com.venuenexus.receipt.entity.ReceiptCounter;
import com.venuenexus.receipt.entity.ReceiptCounterId;
import com.venuenexus.receipt.entity.ReceiptKind;
import com.venuenexus.receipt.repository.ReceiptCounterRepository;
import com.venuenexus.receipt.repository.ReceiptRepository;
import com.venuenexus.refund.entity.Refund;
import com.venuenexus.refund.repository.RefundRepository;
import com.venuenexus.session.api.StaffActor;
import com.venuenexus.venue.entity.Location;
import com.venuenexus.venue.repository.LocationRepository;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Generates atomic sequential receipt numbers, renders sanitized PDF receipts via PDFBox,
 * stores PDFs in {@link ObjectStore}, and generates 15-minute presigned download URLs.
 */
@Service
public class ReceiptService implements ReceiptIssuancePort {

    private static final String AGGREGATE_TYPE = "RECEIPT";
    private static final DateTimeFormatter DATE_COMPACT = DateTimeFormatter.BASIC_ISO_DATE;

    private final ReceiptRepository receiptRepository;
    private final ReceiptCounterRepository receiptCounterRepository;
    private final PaymentDataPort paymentRepository;
    private final RefundRepository refundRepository;
    private final LocationRepository locationRepository;
    private final OrderBillingQueryPort orderBillingQueryPort;
    private final ObjectStore objectStore;
    private final AuditLogService auditLogService;
    private final OutboxEventRepository outboxEventRepository;
    private final NexusMetrics metrics;
    private final NexusSprint3Properties properties;
    private final ObjectMapper objectMapper;
    private final DataSource dataSource;
    private final Clock clock;
    private volatile Boolean postgresDatabase;

    public ReceiptService(
            ReceiptRepository receiptRepository,
            ReceiptCounterRepository receiptCounterRepository,
            PaymentDataPort paymentRepository,
            RefundRepository refundRepository,
            LocationRepository locationRepository,
            OrderBillingQueryPort orderBillingQueryPort,
            ObjectStore objectStore,
            AuditLogService auditLogService,
            OutboxEventRepository outboxEventRepository,
            NexusMetrics metrics,
            NexusSprint3Properties properties,
            ObjectMapper objectMapper,
            DataSource dataSource,
            Clock clock
    ) {
        this.receiptRepository = Objects.requireNonNull(receiptRepository);
        this.receiptCounterRepository = Objects.requireNonNull(receiptCounterRepository);
        this.paymentRepository = Objects.requireNonNull(paymentRepository);
        this.refundRepository = Objects.requireNonNull(refundRepository);
        this.locationRepository = Objects.requireNonNull(locationRepository);
        this.orderBillingQueryPort = Objects.requireNonNull(orderBillingQueryPort);
        this.objectStore = Objects.requireNonNull(objectStore);
        this.auditLogService = Objects.requireNonNull(auditLogService);
        this.outboxEventRepository = Objects.requireNonNull(outboxEventRepository);
        this.metrics = Objects.requireNonNull(metrics);
        this.properties = Objects.requireNonNull(properties);
        this.objectMapper = Objects.requireNonNull(objectMapper);
        this.dataSource = dataSource;
        this.clock = Objects.requireNonNull(clock);
    }

    @Override
    @Transactional
    public ReceiptSummary issuePaymentReceipt(UUID tenantId, UUID venueId, UUID sessionId, UUID paymentId) {
        Receipt existing = receiptRepository.findByTenantIdAndPaymentIdAndKind(
                tenantId, paymentId, ReceiptKind.PAYMENT).orElse(null);
        if (existing != null) {
            return toSummary(existing);
        }

        Payment payment = paymentRepository.findByTenantIdAndId(tenantId, paymentId)
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Payment not found"));
        Location location = locationRepository.findByTenantIdAndId(tenantId, venueId).orElse(null);
        LocalDate receiptDate = resolveVenueDate(location);
        String receiptNo = allocateReceiptNumber(tenantId, venueId, location, receiptDate, false);
        String bucket = properties.getStorage().getReceiptsBucket();
        String objectKey = buildObjectKey(tenantId, venueId, receiptNo);

        List<ReceiptLineItem> items = orderBillingQueryPort.findReceiptLineItems(tenantId, paymentId, sessionId);
        byte[] pdfBytes = renderPaymentPdf(receiptNo, location, payment, items);
        objectStore.put(bucket, objectKey, new ByteArrayInputStream(pdfBytes), pdfBytes.length, "application/pdf");

        OffsetDateTime now = OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC);
        Receipt saved = receiptRepository.save(Receipt.builder()
                .tenantId(tenantId)
                .venueId(venueId)
                .sessionId(sessionId)
                .paymentId(paymentId)
                .receiptNo(receiptNo)
                .kind(ReceiptKind.PAYMENT)
                .objectKey(objectKey)
                .issuedAt(now)
                .build());

        metrics.recordReceiptIssued();
        emitOutbox(tenantId, venueId, saved.getId(), "receipt.issued", null, now.toInstant(), Map.of(
                "receiptId", saved.getId().toString(),
                "receiptNo", receiptNo,
                "kind", ReceiptKind.PAYMENT.name(),
                "paymentId", paymentId.toString()
        ));
        return toSummary(saved);
    }

    @Override
    @Transactional
    public ReceiptSummary issueRefundReceipt(UUID tenantId, UUID venueId, UUID sessionId, UUID refundId) {
        Receipt existing = receiptRepository.findByTenantIdAndRefundIdAndKind(
                tenantId, refundId, ReceiptKind.REFUND).orElse(null);
        if (existing != null) {
            return toSummary(existing);
        }

        Refund refund = refundRepository.findByTenantIdAndId(tenantId, refundId)
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Refund not found"));
        Payment payment = paymentRepository.findByTenantIdAndId(tenantId, refund.getPaymentId())
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Payment not found"));
        Location location = locationRepository.findByTenantIdAndId(tenantId, venueId).orElse(null);

        LocalDate receiptDate = resolveVenueDate(location);
        String receiptNo = allocateReceiptNumber(tenantId, venueId, location, receiptDate, true);
        String bucket = properties.getStorage().getReceiptsBucket();
        String objectKey = buildObjectKey(tenantId, venueId, receiptNo);

        byte[] pdfBytes = renderRefundPdf(receiptNo, location, payment, refund);
        objectStore.put(bucket, objectKey, new ByteArrayInputStream(pdfBytes), pdfBytes.length, "application/pdf");

        OffsetDateTime now = OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC);
        Receipt saved = receiptRepository.save(Receipt.builder()
                .tenantId(tenantId)
                .venueId(venueId)
                .sessionId(sessionId)
                .paymentId(payment.getId())
                .refundId(refundId)
                .receiptNo(receiptNo)
                .kind(ReceiptKind.REFUND)
                .objectKey(objectKey)
                .issuedAt(now)
                .build());

        metrics.recordReceiptIssued();
        emitOutbox(tenantId, venueId, saved.getId(), "receipt.issued", null, now.toInstant(), Map.of(
                "receiptId", saved.getId().toString(),
                "receiptNo", receiptNo,
                "kind", ReceiptKind.REFUND.name(),
                "refundId", refundId.toString()
        ));
        return toSummary(saved);
    }

    @Transactional(readOnly = true)
    public List<ReceiptResponse> listCustomerReceipts(UUID tenantId, UUID sessionId) {
        return receiptRepository.findByTenantIdAndSessionIdOrderByIssuedAtDesc(tenantId, sessionId)
                .stream()
                .map(this::toReceiptResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public ReceiptResponse getCustomerReceipt(UUID tenantId, UUID sessionId, UUID receiptId) {
        Receipt receipt = receiptRepository.findByTenantIdAndId(tenantId, receiptId)
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Receipt not found"));
        if (!receipt.getSessionId().equals(sessionId)) {
            throw new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Receipt not found");
        }
        return toReceiptResponse(receipt);
    }

    @Transactional
    public ReceiptResponse resendReceipt(UUID tenantId, UUID receiptId, StaffActor actor) {
        Receipt receipt = receiptRepository.findByTenantIdAndId(tenantId, receiptId)
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Receipt not found"));
        if (actor != null && !canAccessVenue(actor, receipt.getVenueId())) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "Staff member is not scoped to this venue");
        }

        ReceiptResponse response = toReceiptResponse(receipt);
        UUID actorId = actor != null ? actor.userId() : null;
        metrics.recordReceiptResent();
        auditLogService.record(AuditEvent.success(
                tenantId,
                actorId,
                AuditEventType.RECEIPT_RESENT,
                currentTraceId(),
                null,
                Map.of(
                        "receiptId", receipt.getId().toString(),
                        "receiptNo", receipt.getReceiptNo(),
                        "sessionId", receipt.getSessionId().toString()
                )
        ));
        emitOutbox(tenantId, receipt.getVenueId(), receipt.getId(), "receipt.resent", actorId,
                Instant.now(clock), Map.of(
                        "receiptId", receipt.getId().toString(),
                        "receiptNo", receipt.getReceiptNo()
                ));
        return response;
    }

    private static boolean canAccessVenue(StaffActor actor, UUID venueId) {
        if (actor.roles().contains("TENANT_ADMIN") && actor.venueIds().isEmpty()) {
            return true;
        }
        return actor.venueIds().contains(venueId);
    }

    private String allocateReceiptNumber(
            UUID tenantId,
            UUID venueId,
            Location location,
            LocalDate day,
            boolean refund
    ) {
        int nextSeq = nextDailySequence(tenantId, venueId, day);
        String venueCode = resolveVenuePrefix(location, venueId);
        String datePart = day.format(DATE_COMPACT);
        String seqPart = String.format("%04d", nextSeq);
        return (refund ? "RF-" : "") + venueCode + "-" + datePart + "-" + seqPart;
    }

    private synchronized int nextDailySequence(UUID tenantId, UUID venueId, LocalDate day) {
        if (isPostgreSql()) {
            return receiptCounterRepository.incrementAndGetNextSeq(tenantId, venueId, day);
        }
        ReceiptCounterId id = new ReceiptCounterId(tenantId, venueId, day);
        ReceiptCounter counter = receiptCounterRepository.findByTenantIdAndId(tenantId, id)
                .orElseGet(() -> ReceiptCounter.builder().id(id).tenantId(tenantId).lastSeq(0).build());
        counter.setLastSeq(counter.getLastSeq() + 1);
        receiptCounterRepository.save(counter);
        return counter.getLastSeq();
    }

    private LocalDate resolveVenueDate(Location location) {
        ZoneId zoneId = ZoneOffset.UTC;
        if (location != null && location.getTimezone() != null && !location.getTimezone().isBlank()) {
            try {
                zoneId = ZoneId.of(location.getTimezone());
            } catch (Exception ignored) {
                zoneId = ZoneOffset.UTC;
            }
        }
        return LocalDate.now(clock.withZone(zoneId));
    }

    private static String resolveVenuePrefix(Location location, UUID venueId) {
        String raw = location != null ? location.getLocationCode() : null;
        if (raw == null || raw.isBlank()) {
            raw = location != null ? location.getName() : null;
        }
        if (raw != null) {
            String sanitized = raw.replaceAll("[^A-Za-z0-9]", "").toUpperCase();
            if (!sanitized.isBlank()) {
                return sanitized.length() > 6 ? sanitized.substring(0, 6) : sanitized;
            }
        }
        return "VN" + venueId.toString().replace("-", "").substring(0, 4).toUpperCase();
    }

    private String buildObjectKey(UUID tenantId, UUID venueId, String receiptNo) {
        return tenantId + "/" + venueId + "/" + receiptNo + ".pdf";
    }

    private byte[] renderPaymentPdf(
            String receiptNo,
            Location location,
            Payment payment,
            List<ReceiptLineItem> items
    ) {
        List<String> lines = new ArrayList<>();
        lines.add("VENUE NEXUS - TAX RECEIPT");
        lines.add("Receipt No: " + receiptNo);
        lines.add("Venue: " + (location != null ? location.getName() : payment.getVenueId()));
        lines.add("Session: " + payment.getSessionId());
        lines.add("Payment ID: " + payment.getId());
        lines.add("Provider: " + payment.getProvider()
                + (payment.getMethod() != null ? " (" + payment.getMethod() + ")" : ""));
        lines.add("Currency: " + payment.getCurrency());
        lines.add("------------------------------------------------------------");
        if (items.isEmpty()) {
            lines.add("Session settlement total: INR " + MoneyUtils.paiseToBigDecimal(payment.getAmountPaise()));
        } else {
            for (ReceiptLineItem item : items) {
                lines.add(item.quantity() + " x " + safePdfText(item.name())
                        + " @ " + MoneyUtils.paiseToBigDecimal(item.unitPricePaise())
                        + " = INR " + MoneyUtils.paiseToBigDecimal(item.lineTotalPaise()));
            }
            lines.add("------------------------------------------------------------");
        }
        lines.add("TOTAL PAID: INR " + MoneyUtils.paiseToBigDecimal(payment.getAmountPaise()));
        return renderLinesToPdf(lines);
    }

    private byte[] renderRefundPdf(
            String receiptNo,
            Location location,
            Payment payment,
            Refund refund
    ) {
        List<String> lines = List.of(
                "VENUE NEXUS - REFUND RECEIPT",
                "Receipt No: " + receiptNo,
                "Venue: " + (location != null ? location.getName() : refund.getVenueId()),
                "Session: " + payment.getSessionId(),
                "Original Payment ID: " + payment.getId(),
                "Refund ID: " + refund.getId(),
                "Reason: " + safePdfText(refund.getReason()),
                "------------------------------------------------------------",
                "TOTAL REFUNDED: INR " + MoneyUtils.paiseToBigDecimal(refund.getAmountPaise())
        );
        return renderLinesToPdf(lines);
    }

    private byte[] renderLinesToPdf(List<String> lines) {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            PDType1Font titleFont = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            PDType1Font bodyFont = new PDType1Font(Standard14Fonts.FontName.HELVETICA);

            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                float y = 780f;
                for (int i = 0; i < lines.size() && y > 60f; i++) {
                    cs.beginText();
                    cs.setFont(i == 0 ? titleFont : bodyFont, i == 0 ? 14 : 10);
                    cs.newLineAtOffset(50f, y);
                    cs.showText(safePdfText(lines.get(i)));
                    cs.endText();
                    y -= (i == 0 ? 24f : 16f);
                }
            }
            doc.save(out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to generate PDF receipt", ex);
        }
    }

    private static String safePdfText(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            sb.append((c >= 32 && c <= 126) ? c : ' ');
        }
        return sb.toString();
    }

    private ReceiptResponse toReceiptResponse(Receipt receipt) {
        int expiryMinutes = Math.max(1, properties.getStorage().getPresignExpiryMinutes());
        String bucket = properties.getStorage().getReceiptsBucket();
        String url = objectStore.presignGet(bucket, receipt.getObjectKey(), Duration.ofMinutes(expiryMinutes));
        return new ReceiptResponse(
                receipt.getId(),
                receipt.getReceiptNo(),
                receipt.getKind(),
                receipt.getSessionId(),
                receipt.getPaymentId(),
                receipt.getRefundId(),
                receipt.getIssuedAt() != null ? receipt.getIssuedAt().toInstant() : null,
                url,
                expiryMinutes
        );
    }

    private ReceiptSummary toSummary(Receipt receipt) {
        return new ReceiptSummary(
                receipt.getId(),
                receipt.getReceiptNo(),
                properties.getStorage().getReceiptsBucket(),
                receipt.getObjectKey()
        );
    }

    private boolean isPostgreSql() {
        Boolean cached = postgresDatabase;
        if (cached != null) {
            return cached;
        }
        if (dataSource == null) {
            postgresDatabase = false;
            return false;
        }
        try (Connection connection = dataSource.getConnection()) {
            String product = connection.getMetaData().getDatabaseProductName();
            boolean pg = product != null && product.toLowerCase().contains("postgres");
            postgresDatabase = pg;
            return pg;
        } catch (SQLException ex) {
            postgresDatabase = false;
            return false;
        }
    }

    private void emitOutbox(
            UUID tenantId,
            UUID locationId,
            UUID aggregateId,
            String eventType,
            UUID actorId,
            Instant occurredAt,
            Map<String, Object> payload
    ) {
        UUID outboxId = UUID.randomUUID();
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("eventId", outboxId.toString());
        envelope.put("eventType", eventType);
        envelope.put("eventVersion", 1);
        envelope.put("occurredAt", occurredAt.toString());
        envelope.put("tenantId", tenantId.toString());
        envelope.put("locationId", locationId.toString());
        envelope.put("traceId", currentTraceId());
        envelope.put("actor", actorId != null
                ? Map.of("type", "STAFF", "id", actorId.toString())
                : Map.of("type", "SYSTEM"));
        envelope.put("payload", payload);

        outboxEventRepository.save(OutboxEvent.builder()
                .tenantId(tenantId)
                .locationId(locationId)
                .eventType(eventType)
                .aggregateType(AGGREGATE_TYPE)
                .aggregateId(aggregateId.toString())
                .payload(serializeJson(envelope))
                .status("PENDING")
                .attempts(0)
                .createdAt(OffsetDateTime.ofInstant(occurredAt, ZoneOffset.UTC))
                .build());
    }

    private String serializeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize receipt outbox payload", ex);
        }
    }

    private static String currentTraceId() {
        String traceId = TraceIdFilter.getCurrentTraceId();
        return (traceId == null || traceId.isBlank()) ? UUID.randomUUID().toString() : traceId;
    }
}
