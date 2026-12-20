package com.venuenexus.refund;

import com.venuenexus.payment.entity.Payment;
import com.venuenexus.payment.entity.PaymentStatus;
import com.venuenexus.payment.repository.PaymentRepository;
import com.venuenexus.refund.entity.Refund;
import com.venuenexus.refund.entity.RefundStatus;
import com.venuenexus.refund.repository.RefundRepository;
import com.venuenexus.settings.repository.LocationSettingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class RefundRequestService {

    private static final int DEFAULT_REFUND_WINDOW_DAYS = 7;

    private final PaymentRepository paymentRepository;
    private final RefundRepository refundRepository;
    private final LocationSettingRepository locationSettingRepository;

    @Transactional
    public Refund requestRefund(
            UUID tenantId,
            UUID venueId,
            UUID paymentId,
            long amountPaise,
            String reason,
            UUID requestedBy,
            String idempotencyKey) {
        validateRequest(amountPaise, reason, idempotencyKey);

        Refund existing = findMatchingIdempotentRequest(
                tenantId, paymentId, amountPaise, reason, requestedBy, idempotencyKey);
        if (existing != null) {
            return existing;
        }

        Payment payment = paymentRepository.findByTenantIdAndVenueIdAndIdForUpdate(tenantId, venueId, paymentId)
                .orElseThrow(() -> new IllegalArgumentException("Paid payment was not found in the requested tenant and venue"));
        existing = findMatchingIdempotentRequest(
                tenantId, paymentId, amountPaise, reason, requestedBy, idempotencyKey);
        if (existing != null) {
            return existing;
        }
        if (payment.getStatus() != PaymentStatus.PAID || payment.getPaidAt() == null) {
            throw new IllegalArgumentException("Refunds can only be requested for a paid payment");
        }

        int refundWindowDays = locationSettingRepository
                .findByTenantIdAndIdLocationId(tenantId, venueId)
                .map(setting -> setting.getRefundWindowDays())
                .orElse(DEFAULT_REFUND_WINDOW_DAYS);
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        if (now.isAfter(payment.getPaidAt().plusDays(refundWindowDays))) {
            throw new IllegalArgumentException("The configured refund window has expired");
        }

        long reservedPaise = Math.max(
                payment.getRefundedPaise(),
                refundRepository.sumReservedRefundPaiseByTenantIdAndPaymentId(tenantId, paymentId));
        if (amountPaise > payment.getAmountPaise() - reservedPaise) {
            throw new IllegalArgumentException("Refund amount exceeds the remaining refundable payment amount");
        }

        return refundRepository.save(Refund.builder()
                .tenantId(tenantId)
                .venueId(venueId)
                .paymentId(paymentId)
                .amountPaise(amountPaise)
                .reason(reason)
                .status(RefundStatus.REQUESTED)
                .requestedBy(requestedBy)
                .idempotencyKey(idempotencyKey)
                .requestedAt(now)
                .build());
    }

    private Refund findMatchingIdempotentRequest(
            UUID tenantId,
            UUID paymentId,
            long amountPaise,
            String reason,
            UUID requestedBy,
            String idempotencyKey) {
        Refund existing = refundRepository.findByTenantIdAndIdempotencyKey(tenantId, idempotencyKey).orElse(null);
        if (existing != null && (!existing.getPaymentId().equals(paymentId)
                || existing.getAmountPaise() != amountPaise
                || !existing.getReason().equals(reason)
                || !existing.getRequestedBy().equals(requestedBy))) {
            throw new IllegalArgumentException("Idempotency key was already used for a different refund request");
        }
        return existing;
    }

    private void validateRequest(long amountPaise, String reason, String idempotencyKey) {
        if (amountPaise <= 0) {
            throw new IllegalArgumentException("Refund amount must be positive");
        }
        if (reason == null || reason.isBlank() || reason.length() > 200) {
            throw new IllegalArgumentException("Refund reason must contain 1 to 200 characters");
        }
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 64) {
            throw new IllegalArgumentException("Refund idempotency key must contain 1 to 64 characters");
        }
    }
}
