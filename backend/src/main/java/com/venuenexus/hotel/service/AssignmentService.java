package com.venuenexus.hotel.service;

import java.util.*;
import java.time.*;
import java.sql.Timestamp;
import org.springframework.jdbc.core.*;
import org.springframework.transaction.annotation.Transactional;
import static com.venuenexus.hotel.service.Hotel.*;

import java.util.function.ToLongFunction;

@Transactional
public class AssignmentService {
    private final Hotel h;
    private final ToLongFunction<String> increment;
    private final String fallback;
    AssignmentService(Hotel h,ToLongFunction<String> increment) { this(h,increment,"LEAST_LOADED"); }
    AssignmentService(Hotel h,ToLongFunction<String> increment,String fallback) {
        if(!Set.of("LEAST_LOADED","ROUND_ROBIN").contains(fallback))
            throw new IllegalArgumentException("Invalid nexus.assignment.default-rule");
        this.h=h; this.increment=increment; this.fallback=fallback;
    }

    public void availability(User u,boolean on) {
        h.db.update("""
            insert into staff_availability(tenant_id,user_id,on_duty,changed_at) values(?,?,?,?)
            on conflict(tenant_id,user_id) do update set on_duty=excluded.on_duty,changed_at=excluded.changed_at
            """,u.scope().tenant(),u.id(),on,h.now());
    }
    public List<Map<String,Object>> candidates(Scope s,String department) {
        return h.db.queryForList("""
            select a.user_id as "userId",u.display_name as "name",
            (select count(*) from service_request r where r.tenant_id=a.tenant_id and r.venue_id=u.location_id
             and r.assigned_to=a.user_id and r.status in ('NEW','ACCEPTED','IN_PROGRESS','REOPENED')) as "openTasks",
            (select max(created_at) from request_history where tenant_id=a.tenant_id and reason='ASSIGNED:' || a.user_id::text) as "lastAssigned"
            from staff_availability a join app_user u on u.id=a.user_id and u.tenant_id=a.tenant_id
            join staff_department d on d.user_id=u.id and d.tenant_id=u.tenant_id
            where a.tenant_id=? and u.location_id=? and d.department=? and a.on_duty and u.status='ACTIVE'
            and u.role in ('STAFF','SUPERVISOR','VENUE_MANAGER','TENANT_ADMIN')
            order by a.user_id for share of a,u,d
            """,s.tenant(),s.venue(),department);
    }
    UUID choose(Scope s,String department) {
        h.db.queryForObject("select pg_advisory_xact_lock(hashtext(?))",Object.class,s.tenant()+":"+s.venue());
        var people=candidates(s,department);
        if(people.isEmpty()) return null;
        var rules=h.db.queryForList("select assignment_rule from location_setting where tenant_id=? and location_id=?",
            String.class,s.tenant(),s.venue());
        if("ROUND_ROBIN".equals(rules.isEmpty()?fallback:rules.getFirst())) {
            long n=increment.applyAsLong("nexus:s4:rr:"+s.tenant()+":"+s.venue()+":"+department);
            return (UUID)people.get(Math.floorMod(n-1,people.size())).get("userId");
        }
        people.sort(Comparator.<Map<String,Object>>comparingLong(p->((Number)p.get("openTasks")).longValue())
            .thenComparing(p->(Timestamp)p.get("lastAssigned"),Comparator.nullsFirst(Comparator.naturalOrder())));
        return (UUID)people.getFirst().get("userId");
    }
    void eligible(Scope s,String dept,UUID id) {
        check(candidates(s,dept).stream().anyMatch(p->id.equals(p.get("userId"))),409,"STAFF_UNAVAILABLE");
    }
    void record(Scope s,UUID id,String status,UUID worker,UUID actor) {
        if(worker==null) {
            h.notifyRole(s,id,"SUPERVISOR","Service request needs assignment","unassigned");
            h.event(s,"request.unassigned",id,Map.of("notifyRole","SUPERVISOR"));
            return;
        }
        h.db.update("""
            insert into request_history(id,tenant_id,request_id,from_status,to_status,actor_type,actor_id,reason,created_at)
            values(?,?,?,?,?,?,?,?,?)
            """,UUID.randomUUID(),s.tenant(),id,status,status,actor==null?"SYSTEM":"STAFF",actor,"ASSIGNED:"+worker,h.now());
        h.event(s,"request.assigned",id,Map.of("assignedTo",worker));
    }
    public void reassign(User u,UUID id,UUID worker,long version) {
        u.supervisor();
        var r=h.request(u.scope(),id);
        eligible(u.scope(),(String)r.get("department"),worker);
        assign(u.scope(),id,worker,version,(String)r.get("status"),u.id());
        h.audit(u.scope(),u.id(),"REQUEST_STATUS_CHANGED",id,"REASSIGN");
    }
    private void assign(Scope s,UUID id,UUID worker,long version,String status,UUID actor) {
        changed(h.db.update("update service_request set assigned_to=?,version=version+1 where tenant_id=? and venue_id=? and id=? and version=? and status in "+OPEN,
            worker,s.tenant(),s.venue(),id,version));
        record(s,id,status,worker,actor);
    }
    private static final String WAITING="and r.status in "+OPEN+"""
         and r.assigned_to is null and exists(select 1 from stay a where a.id=r.stay_id
         and a.tenant_id=r.tenant_id and a.venue_id=r.venue_id and a.status='ACTIVE' and a.check_out_at>?)
        """;
    /** Phase 5 ASSIGN_DEPARTMENT may only fill an open vacancy in the original department. */
    public boolean assignDepartment(Scope s,UUID id,String department) {
        var rows=h.rows(s,WAITING+" and r.id=? for update of r",h.now(),id);
        if(rows.isEmpty()) return false;
        check(Objects.equals(department,rows.getFirst().get("department")),422,"RULE_ACTION_NOT_ALLOWED");
        return fill(s,rows.getFirst());
    }
    private boolean fill(Scope s,Map<String,Object> row) {
        UUID worker=choose(s,(String)row.get("department"));
        if(worker==null) return false;
        UUID id=(UUID)row.get("id");
        assign(s,id,worker,(Long)row.get("version"),(String)row.get("status"),null);
        h.audit(s,null,"REQUEST_STATUS_CHANGED",id,"ASSIGNED");
        return true;
    }
    public void retry(Scope s) {
        for(var r:h.rows(s,WAITING+" order by r.due_at for update of r skip locked",h.now())) fill(s,r);
    }
}
