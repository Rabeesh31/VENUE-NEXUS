package com.venuenexus.standalone;

import com.venuenexus.port.SessionBillPort;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * STAND-IN: replaced by team code on merge.
 *
 * <p>Returns zero outstanding balance by default in standalone/test mode.
 */
@Component
@Profile({"standalone", "test"})
public class StandInSessionBillPort implements SessionBillPort {

    @Override
    public long outstanding(UUID sessionId) {
        return 0L;
    }
}
