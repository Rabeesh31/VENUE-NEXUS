package com.venuenexus.session.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Closes active sessions that exceeded the idle timeout (15 min) or absolute lifetime (6 hours) every 60 seconds.
 */
@Component
public class ActiveSessionExpiryJob {

    private static final Logger log = LoggerFactory.getLogger(ActiveSessionExpiryJob.class);
    private static final int BATCH_SIZE = 100;

    private final SessionServiceImpl sessionService;

    public ActiveSessionExpiryJob(SessionServiceImpl sessionService) {
        this.sessionService = sessionService;
    }

    @Scheduled(fixedDelayString = "60000")
    public void expireIdleAndAbsoluteSessions() {
        int expired = sessionService.expireIdleAndAbsoluteBatch(BATCH_SIZE);
        if (expired > 0) {
            log.info("Expired {} active sessions due to idle/absolute timeout", expired);
        }
    }
}
