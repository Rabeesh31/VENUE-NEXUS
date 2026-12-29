package com.venuenexus.hotel.service;

import java.util.*;
import java.time.*;
import java.sql.Timestamp;
import org.springframework.jdbc.core.*;
import org.springframework.transaction.annotation.Transactional;
import static com.venuenexus.hotel.service.Hotel.*;

import jakarta.validation.constraints.*;

@Transactional
public class RequestWorkflowService {
    private final Hotel h;
    private final AssignmentService assignment;
    private final Duration confirmWindow;
    RequestWorkflowService(Hotel h,AssignmentService assignment) { this(h,assignment,30); }
    RequestWorkflowService(Hotel h,AssignmentService assignment,int minutes) {
        if(minutes<=0) throw new IllegalArgumentException("Invalid nexus.request.confirm-window-minutes");
        this.h=h; this.assignment=assignment; this.confirmWindow=Duration.ofMinutes(minutes);
    }
    public record Input(@NotNull UUID requestTypeId,@Size(max=300) String note) {}

    public UUID session(User u,boolean write) {
        u.require(u.guest() || (!write && u.role().equals("VIEW")));
        var s=u.scope();
        String active=write?"""
            and c.state='ACTIVE' and c.expires_at>? and a.status='ACTIVE' and a.check_in_at<=? and a.check_out_at>?
            and exists(select 1 from resource_type_config f where f.tenant_id=a.tenant_id
            and f.resource_type='ROOM' and f.enabled and f.capabilities @> '{"requests":true}')
            for update of a,c
            """:"";
        var args=new ArrayList<Object>(List.of(s.tenant(),s.venue(),u.id()));
        if(write) Collections.addAll(args,h.now(),h.now(),h.now());
        var ids=h.db.queryForList("""
            select a.id from customer_session c join stay a on c.stay_id=a.id and c.tenant_id=a.tenant_id
            and c.venue_id=a.venue_id and c.resource_id=a.resource_id
            where c.tenant_id=? and c.venue_id=? and c.id=? and c.session_kind='STAY'
            """+active,UUID.class,args.toArray());
        check(ids.size()==1,409,"STAY_NOT_ACTIVE");
        return ids.getFirst();
    }
    public UUID create(User u,String key,Input in) {
        check(key!=null && !key.isBlank() && key.length()<=64,400,"INVALID_IDEMPOTENCY_KEY");
        UUID stay=session(u,true);
        var s=u.scope();
        var prior=h.rows(s,"and r.session_id=? and r.idempotency_key=?",u.id(),key);
        if(!prior.isEmpty()) {
            var r=prior.getFirst();
            check(in.requestTypeId.equals(r.get("request_type_id")) && Objects.equals(in.note,r.get("note")),409,"IDEMPOTENCY_CONFLICT");
            return (UUID)r.get("id");
        }
        var types=h.db.queryForList("""
            select department,sla_minutes from request_type where tenant_id=? and venue_id=? and id=? and active for share
            """,s.tenant(),s.venue(),in.requestTypeId);
        check(!types.isEmpty(),409,"REQUEST_TYPE_INACTIVE");
        var type=types.getFirst();
        String dept=(String)type.get("department");
        UUID worker=assignment.choose(s,dept);
        UUID id=UUID.randomUUID();
        var now=h.now();
        var due=Timestamp.from(now.toInstant().plusSeconds(60L*(int)type.get("sla_minutes")));
        changed(h.db.update("""
            insert into service_request(id,tenant_id,venue_id,session_id,stay_id,resource_id,request_type_id,note,
            due_at,assigned_to,created_at,status_changed_at,idempotency_key)
            select ?,tenant_id,venue_id,?,id,resource_id,?,?,?,?,?,?,? from stay where tenant_id=? and venue_id=? and id=?
            """,id,u.id(),in.requestTypeId,in.note,due,worker,now,now,key,s.tenant(),s.venue(),stay));
        history(s,id,null,"NEW","CUSTOMER",u.id(),"CREATE");
        h.event(s,"request.created",id,Map.of("requestTypeId",in.requestTypeId,"department",dept,
            "dueAt",due.toInstant().toString(),"status","NEW","priority","NORMAL"));
        h.audit(s,null,"REQUEST_CREATED",id,"CREATE");
        assignment.record(s,id,"NEW",worker,null);
        return id;
    }
    private void history(Scope s,UUID id,String from,String to,String actor,UUID user,String reason) {
        h.db.update("""
            insert into request_history(id,tenant_id,request_id,from_status,to_status,actor_type,actor_id,reason,created_at)
            values(?,?,?,?,?,?,?,?,?)
            """,UUID.randomUUID(),s.tenant(),id,from,to,actor,user,reason,h.now());
    }
    /** Phase 5 SET_PRIORITY. Only raises open work to HIGH. Replays are no-ops. */
    public boolean raisePriority(Scope scope,UUID id) {
        return raise(scope,id,null,null);
    }
    public void raisePriority(User supervisor,UUID id,long version) {
        supervisor.supervisor();
        check(raise(supervisor.scope(),id,version,supervisor.id()),409,"ALREADY_HANDLED");
    }
    private boolean raise(Scope s,UUID id,Long version,UUID actor) {
        int updated=h.db.update("""
            update service_request r set priority='HIGH',version=version+1
            where tenant_id=? and venue_id=? and id=? and priority='NORMAL'
            and version=coalesce(?::bigint,version)
            and exists(select 1 from stay a where a.id=r.stay_id and a.tenant_id=r.tenant_id
                and a.venue_id=r.venue_id and a.status='ACTIVE' and a.check_out_at>?)
            and status in
            """+OPEN,s.tenant(),s.venue(),id,version,h.now());
        if(updated==0) return false;
        h.audit(s,actor,"REQUEST_STATUS_CHANGED",id,"HIGH");
        return true;
    }
    public void action(User u,UUID id,String action,Long expected) {
        var s=u.scope();
        if(u.guest()) session(u,true);
        var r=h.request(s,id);
        var from=(String)r.get("status");
        UUID worker=(UUID)r.get("assigned_to");
        String next=null;
        if(u.guest()) {
            check(u.id().equals(r.get("session_id")),404,"NOT_FOUND");
            if(action.equals("cancel") && Set.of("NEW","ACCEPTED").contains(from)) next="CANCELLED";
            if(from.equals("DONE") && within(r)) {
                if(action.equals("confirm")) next="CONFIRMED";
                if(action.equals("reopen")) next="REOPENED";
            }
        } else {
            u.require(!u.role().equals("VIEW"));
            // Lock in the same order as checkout. A stale staff action must not finish an expired stay.
            check(!h.db.queryForList("""
                select id from stay where tenant_id=? and venue_id=? and id=?
                and status='ACTIVE' and check_out_at>? for share
                """,UUID.class,s.tenant(),s.venue(),r.get("stay_id"),h.now()).isEmpty(),409,"ALREADY_HANDLED");
            check(worker==null || worker.equals(u.id()),409,"ALREADY_HANDLED");
            assignment.eligible(s,(String)r.get("department"),u.id());
            if(action.equals("accept") && from.equals("NEW")) next="ACCEPTED";
            if(action.equals("start") && from.equals("ACCEPTED") && worker!=null) next="IN_PROGRESS";
            if(action.equals("complete") && from.equals("IN_PROGRESS") && worker!=null) next="DONE";
        }
        check(expected==null || expected.equals(r.get("version")),409,"ALREADY_HANDLED");
        check(next!=null,409,"INVALID_REQUEST_TRANSITION");
        boolean take=worker==null && !u.guest();
        move(s,r,next,u.role().equals("CUSTOMER")?"CUSTOMER":"STAFF",u.id(),action,take?u.id():worker);
        if(take) assignment.record(s,id,next,u.id(),u.id());
        if(next.equals("REOPENED")) move(s,h.request(s,id),"ACCEPTED","SYSTEM",null,"REOPEN",worker);
    }
    boolean within(Map<String,Object> r) {
        return ((Timestamp)r.get("done_at")).toInstant().plus(confirmWindow).isAfter(h.clock.instant());
    }
    private void move(Scope s,Map<String,Object> r,String next,String actor,UUID user,String reason,UUID worker) {
        UUID id=(UUID)r.get("id");
        String from=(String)r.get("status");
        var now=h.now();
        changed(h.db.update("""
            update service_request set status=?,status_changed_at=?,version=version+1,assigned_to=?,done_at=?
            where tenant_id=? and venue_id=? and id=? and version=? and status=?
            """,next,now,worker,next.equals("DONE")?now:next.equals("CONFIRMED")?r.get("done_at"):null,
            s.tenant(),s.venue(),id,r.get("version"),from));
        history(s,id,from,next,actor,user,reason);
        var payload=new HashMap<String,Object>();
        payload.put("fromStatus",from); payload.put("status",next); payload.put("reason",reason);
        payload.put("department",r.get("department")); payload.put("assignedTo",worker);
        payload.put("priority",r.get("priority"));
        payload.put("requestTypeId",r.get("request_type_id"));
        if(reason.equals("STAY_ENDED")) payload.put("notifyRole","STAFF");
        if(next.equals("DONE")) {
            long seconds=Math.max(0,Duration.between(((Timestamp)r.get("created_at")).toInstant(),now.toInstant()).getSeconds());
            payload.put("resolveSeconds",seconds);
            afterCommit(()->h.metrics.summary("request_resolve_seconds").record(seconds));
        }
        if(reason.equals("STAY_ENDED")) h.notifyRole(s,id,"STAFF","Stay ended. Request cancelled.","ended");
        h.event(s,"request.status_changed",id,payload);
        h.audit(s,actor.equals("STAFF")?user:null,"REQUEST_STATUS_CHANGED",id,reason);
    }
    public void cancelStay(Scope s,UUID stay) {
        for(var r:h.rows(s,"and r.stay_id=? and r.status in "+OPEN+" order by r.id for update of r",stay))
            move(s,r,"CANCELLED","SYSTEM",null,"STAY_ENDED",(UUID)r.get("assigned_to"));
    }
    public void confirmDue(Scope s) {
        for(var r:h.rows(s,"and r.status='DONE' and r.done_at<=? for update of r skip locked",
                Timestamp.from(h.clock.instant().minus(confirmWindow))))
            move(s,r,"CONFIRMED","SYSTEM",null,"AUTO_CONFIRM",(UUID)r.get("assigned_to"));
    }
}
