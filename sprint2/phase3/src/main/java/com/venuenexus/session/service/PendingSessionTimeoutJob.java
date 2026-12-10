package com.venuenexus.session.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Closes unconfirmed pending sessions older than the configured confirmation timeout every 60 seconds.
 */
@Component
public class PendingSessionTimeoutJob {

    private static final Logger log = LoggerFactory.getLogger(PendingSessionTimeoutJob.class);
    private static final int BATCH_SIZE = 100;

    private final SessionServiceImpl sessionService;

    public PendingSessionTimeoutJob(SessionServiceImpl sessionService) {
        this.sessionService = sessionService;
    }

    @Scheduled(fixedDelayString = "60000")
    public void revokeExpiredPendingSessions() {
        int revoked = sessionService.revokeExpiredPendingBatch(BATCH_SIZE);
        if (revoked > 0) {
            log.info("Revoked {} expired pending sessions", revoked);
        }
    }
}
