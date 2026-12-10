package com.venuenexus.standalone;

import com.venuenexus.port.CartPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * STAND-IN: replaced by Phase 4 {@code CartService} on merge.
 *
 * <p>No-op cart clearing adapter for standalone and test execution.
 */
@Component
@Profile({"standalone", "test"})
public class StandInCartPort implements CartPort {

    private static final Logger log = LoggerFactory.getLogger(StandInCartPort.class);

    @Override
    public void clear(UUID tenantId, UUID sessionId) {
        log.debug("STAND-IN CartPort.clear invoked for tenantId={} sessionId={}", tenantId, sessionId);
    }
}
