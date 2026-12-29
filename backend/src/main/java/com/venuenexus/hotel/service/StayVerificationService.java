package com.venuenexus.hotel.service;

import static com.venuenexus.hotel.service.Hotel.*;
import java.time.*;
import java.util.*;
import java.sql.Timestamp;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import com.venuenexus.qr.ScanContextService;
import com.venuenexus.resource.qr.QrTokenService;
import com.venuenexus.stay.service.StayCodeService;
import com.venuenexus.stay.config.StayProperties;

@org.springframework.stereotype.Service
@ConditionalOnProperty(name={"nexus.hotel.enabled","nexus.hotel.live"},havingValue="true")
public class StayVerificationService {
    private final HotelSessionService sessions;
    private final Hotel h;
    private final StayService stays;
    private final ScanContextService scans;
    private final int lockMinutes;

    public StayVerificationService(HotelSessionService sessions, Hotel h, StayService stays,
            @Value("${nexus.security.scan-context-signing-key:${NEXUS_SCAN_CONTEXT_SIGNING_KEY}}") String scanKey,
            @Value("${nexus.security.scan-context-ttl-seconds:120}") int ttl,
            @Value("${nexus.stay.lock-minutes:15}") int minutes) {
        this.sessions=sessions; this.h=h; this.stays=stays; this.lockMinutes=minutes;
        if(minutes<=0) throw new IllegalStateException("Invalid stay lock duration");
        scans=new ScanContextService(scanKey,ttl,h.clock);
    }
    @org.springframework.context.annotation.Bean
    static StayCodeService stayCodes(@Value("${nexus.security.otp-pepper:${NEXUS_OTP_PEPPER:${OTP_PEPPER:}}}") String pepper) {
        if(pepper.isBlank() || pepper.length()<32) throw new IllegalStateException("Configure a strong OTP pepper");
        return new StayCodeService(pepper,new StayProperties(6,15,4));
    }
    private static final String ROOM="""
        select r.tenant_id,r.location_id,r.id,q.id as qr_id,r.display_name,l.name
        from resource_qr q join resource r on q.resource_id=r.id
        join location l on l.id=r.location_id and l.tenant_id=r.tenant_id
        join resource_type_config f on f.tenant_id=r.tenant_id and f.resource_type=r.resource_type
        where r.tenant_id=? and r.resource_type='ROOM' and r.status not in ('DISABLED','MAINTENANCE')
        and f.enabled and f.capabilities @> '{"requests":true}' and q.status='ACTIVE' and q.revoked_at is null
        """;
    public Object resolve(String token) {
        String hash=new QrTokenService().hash(token);
        return sessions.tx.execute(status->{
            UUID tenant=h.db.queryForObject("select lookup_tenant_by_qr_token_hash(?)",UUID.class,hash);
            check(tenant!=null,404,"QR_NOT_FOUND");
            sessions.bind(tenant);
            var room=one(h.db.queryForList(ROOM+" and q.token_hash=?",tenant,hash));
            String scan=scans.issue(tenant,(UUID)room.get("location_id"),(UUID)room.get("id"),(UUID)room.get("qr_id"));
            return Map.of("scanContext",scan,"venueName",room.get("name"),"resourceName",room.get("display_name"));
        });
    }
    public Object verify(String scan,String code) {
        com.venuenexus.qr.ScanClaims c;
        try { c=scans.verify(scan); }
        catch(IllegalArgumentException invalid) { throw new Problem(401,"SCAN_CONTEXT_INVALID"); }
        Scope scope=new Scope(c.tid(),c.vid());
        // Only wrong-code outcomes commit failed attempts. All unexpected errors roll back.
        Object result=sessions.tx.execute(status->{
            sessions.bind(c.tid());
            check(!h.db.queryForList(ROOM+" and r.location_id=? and r.id=? and q.id=? for share of q",
                c.tid(),c.vid(),c.rid(),c.qid()).isEmpty(),401,"SCAN_CONTEXT_INVALID");
            var rows=h.db.queryForList("""
                select id,stay_code_hash,failed_attempts,locked_until from stay where tenant_id=? and venue_id=?
                and resource_id=? and status='ACTIVE' and check_in_at<=? and check_out_at>? for update
                """,c.tid(),c.vid(),c.rid(),h.now(),h.now());
            check(rows.size()==1,409,"STAY_NOT_ACTIVE");
            var row=rows.getFirst();
            var id=(UUID)row.get("id");
            var until=(Timestamp)row.get("locked_until");
            if(until!=null && until.after(h.now())) return new Problem(423,"STAY_LOCKED");
            if(!sessions.codes.verify(code,(String)row.get("stay_code_hash"))) {
                int failures=until==null?(int)row.get("failed_attempts")+1:1;
                Timestamp lock=failures>=3?Timestamp.from(h.clock.instant().plusSeconds(60L*lockMinutes)):null;
                h.db.update("update stay set failed_attempts=?,locked_until=? where tenant_id=? and id=?",
                    failures,lock,c.tid(),id);
                return lock==null?new Problem(401,"STAY_CODE_INVALID"):new Problem(423,"STAY_LOCKED");
            }
            h.db.update("update stay set failed_attempts=0,locked_until=null where tenant_id=? and id=?",c.tid(),id);
            return stays.openVerifiedSession(scope,id);
        });
        if(result instanceof Problem failure) throw failure;
        return result;
    }
}
