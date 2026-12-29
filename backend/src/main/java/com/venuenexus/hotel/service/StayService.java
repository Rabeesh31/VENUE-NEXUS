package com.venuenexus.hotel.service;

import java.util.*;
import java.time.*;
import java.sql.Timestamp;
import org.springframework.jdbc.core.*;
import org.springframework.transaction.annotation.Transactional;
import static com.venuenexus.hotel.service.Hotel.*;

import jakarta.validation.constraints.*;

@Transactional
public class StayService {
    private final Hotel h;
    private final HotelBridge bridge;
    private final RequestWorkflowService workflow;
    private final int max;
    StayService(Hotel h,HotelBridge bridge,RequestWorkflowService workflow,int max) {
        this.h=h; this.bridge=bridge; this.workflow=workflow; this.max=max;
    }
    public record Stay(@NotNull UUID resourceId,@NotBlank @Size(max=80) String guestName,
                @Size(max=40) String bookingRef,@NotNull Instant checkInAt,@NotNull Instant checkOutAt) {}
    public Map<String,Object> create(User u,Stay input) {
        u.supervisor();
        Scope s=u.scope();
        check(input.checkOutAt.isAfter(input.checkInAt) && input.checkOutAt.isAfter(h.clock.instant()),422,"INVALID_DATES");
        var room=one(h.db.queryForList("""
            select b.display_name from resource b join resource_type_config c
            on c.tenant_id=b.tenant_id and c.resource_type=b.resource_type
            where b.tenant_id=? and b.location_id=? and b.id=? and b.resource_type='ROOM'
            and b.status not in ('DISABLED','MAINTENANCE') and c.enabled and c.capabilities @> '{"requests":true}'
            for update of b
            """,s.tenant(),s.venue(),input.resourceId));
        UUID id=UUID.randomUUID();
        var issued=bridge.issue(s,id);
        check(h.db.update("""
            insert into stay(id,tenant_id,venue_id,resource_id,guest_name,booking_ref,stay_code_hash,
            check_in_at,check_out_at,created_by,created_at) values(?,?,?,?,?,?,?,?,?,?,?)
            on conflict(resource_id) where status='ACTIVE' do nothing
            """,id,s.tenant(),s.venue(),input.resourceId,input.guestName,input.bookingRef,issued.hash(),
            Timestamp.from(input.checkInAt),Timestamp.from(input.checkOutAt),u.id(),h.now())==1,409,"ROOM_OCCUPIED");
        h.event(s,"stay.created",id,Map.of("resourceId",input.resourceId));
        h.audit(s,u.id(),"STAY_CREATED",id,"CREATE");
        return Map.of("stayId",id,"stayCode",issued.code(),"roomName",room.get("display_name"));
    }
    /** Called inside Phase 3 verification only after successful code comparison under lock. */
    @Transactional(propagation=org.springframework.transaction.annotation.Propagation.MANDATORY)
    public Object openVerifiedSession(Scope s,UUID id) {
        var room=one(h.db.queryForList("""
            select resource_id from stay where tenant_id=? and venue_id=? and id=? and status='ACTIVE'
            and check_in_at<=? and check_out_at>? for update
            """,UUID.class,s.tenant(),s.venue(),id,h.now(),h.now()));
        check(h.db.queryForObject("""
            select count(*) from customer_session where tenant_id=? and venue_id=? and stay_id=?
            and state='ACTIVE' and expires_at>?
            """,Integer.class,s.tenant(),s.venue(),id,h.now())<max,409,"STAY_SESSION_LIMIT");
        return bridge.createGuestSession(s,id,room);
    }
    public List<?> availableRooms(User u,String query) {
        u.supervisor();
        return h.db.queryForList("""
            select b.id as "resourceId",b.display_name as "roomName",b.resource_code as "roomCode"
            from resource b join resource_type_config c on c.tenant_id=b.tenant_id and c.resource_type=b.resource_type
            where b.tenant_id=? and b.location_id=? and b.resource_type='ROOM'
            and b.status not in ('DISABLED','MAINTENANCE') and c.enabled and c.capabilities @> '{"requests":true}'
            and strpos(lower(b.display_name || ' ' || b.resource_code),lower(?))>0
            and not exists(select 1 from stay a where a.tenant_id=b.tenant_id and a.resource_id=b.id and a.status='ACTIVE')
            order by b.display_name,b.id limit 100
            """,u.scope().tenant(),u.scope().venue(),query.strip());
    }
    public List<?> requests(User u,UUID id) {
        u.supervisor();
        one(h.db.queryForList("select id from stay where tenant_id=? and venue_id=? and id=?",
            UUID.class,u.scope().tenant(),u.scope().venue(),id));
        return h.rows(u.scope(),"and r.stay_id=? order by r.created_at desc",id).stream().map(Hotel::summary).toList();
    }
    public List<?> list(User u,String status) {
        u.supervisor();
        return h.db.queryForList("""
            select a.id as "stayId",a.guest_name as "guestName",a.booking_ref as "bookingRef",a.status,
            a.check_in_at as "checkInAt",a.check_out_at as "checkOutAt",b.display_name as "roomName"
            from stay a join resource b on a.resource_id=b.id and a.tenant_id=b.tenant_id and b.location_id=a.venue_id
            where a.tenant_id=? and a.venue_id=? and a.status=? order by a.check_in_at desc
            """,u.scope().tenant(),u.scope().venue(),status);
    }
    public void end(User u,UUID id) { u.supervisor(); close(u.scope(),id,u.id()); }
    private void close(Scope s,UUID id,UUID actor) {
        int n=h.db.update("update stay set status='ENDED',ended_at=? where tenant_id=? and venue_id=? and id=? and status='ACTIVE'",
            h.now(),s.tenant(),s.venue(),id);
        if(n==0 && actor==null) return;
        changed(n);
        workflow.cancelStay(s,id);
        bridge.revokeByStay(s,id);
        h.event(s,"stay.ended",id,Map.of("reason",actor==null?"EXPIRY":"MANUAL"));
        h.audit(s,actor,"STAY_ENDED",id,"END");
    }
    public void expire(Scope s) {
        h.db.queryForList("""
            select id from stay where tenant_id=? and venue_id=? and status='ACTIVE' and check_out_at<=?
            order by id for update skip locked
            """,UUID.class,s.tenant(),s.venue(),h.now()).forEach(id->close(s,id,null));
    }
}
