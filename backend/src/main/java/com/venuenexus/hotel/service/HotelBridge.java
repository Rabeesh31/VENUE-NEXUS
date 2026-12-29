package com.venuenexus.hotel.service;

import java.util.*;
import java.time.*;
import java.sql.Timestamp;
import org.springframework.jdbc.core.*;
import org.springframework.transaction.annotation.Transactional;
import static com.venuenexus.hotel.service.Hotel.*;

/** Implemented by the shared security/session and tenant-context modules. */
public interface HotelBridge {
    record Issued(String code,String hash) {
        public String toString() { return "[redacted]"; }
    }
    Issued issue(Scope scope,UUID stayId);
    void revokeByStay(Scope scope,UUID stayId);
    Object createGuestSession(Scope scope,UUID stayId,UUID roomId);
    /** Run each callback in its own transaction with tenant and venue context installed. */
    void forEachVenue(java.util.function.Consumer<Scope> action);
}
