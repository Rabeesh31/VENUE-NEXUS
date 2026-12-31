package com.venuenexus.refund.job;

import com.venuenexus.refund.service.RefundService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Objects;

/**
 * Scheduled refund processor fallback when external Temporal workflow orchestration is inactive (TR-3-10).
 */
@Component
public class RefundJob {

    private final RefundService refundService;

    public RefundJob(RefundService refundService) {
        this.refundService = Objects.requireNonNull(refundService, "refundService must not be null");
    }

    @Scheduled(fixedDelayString = "${nexus.refund.poll-ms:60000}")
    public void runPendingRefunds() {
        refundService.processPendingRefunds();
    }
}
