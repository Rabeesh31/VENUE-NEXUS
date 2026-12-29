package com.venuenexus.hotel.service;

import java.util.*;
import java.time.*;
import java.sql.Timestamp;
import org.springframework.jdbc.core.*;
import org.springframework.transaction.annotation.Transactional;
import static com.venuenexus.hotel.service.Hotel.*;

import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

@Transactional
public class SlaService {
    private final Hotel h;
    private final long delay;
    private final Map<Scope,AtomicInteger> counts=new ConcurrentHashMap<>();
    SlaService(Hotel h,int minutes) { this.h=h; delay=minutes*60L; }

    /** Shared by automation and the scheduled sweep. Never skip a level. */
    public boolean escalate(Scope s,UUID id,int level) {
        check(level==1 || level==2,422,"INVALID_LEVEL");
        var now=h.now();
        int n=h.db.update("""
            update service_request set escalation_level=?,sla_breached_at=coalesce(sla_breached_at,?),version=version+1
            where tenant_id=? and venue_id=? and id=? and status in ('NEW','ACCEPTED','IN_PROGRESS')
            and exists(select 1 from stay a where a.id=service_request.stay_id and a.tenant_id=service_request.tenant_id
                and a.venue_id=service_request.venue_id and a.status='ACTIVE' and a.check_out_at>?)
            and escalation_level=? and due_at<? and
            ((sla_breached_at is null and escalation_level=0) or (escalation_level=1 and sla_breached_at<=?))
            """,level,now,s.tenant(),s.venue(),id,now,level-1,now,Timestamp.from(now.toInstant().minusSeconds(delay)));
        if(n==0) return false;
        String role=level==1?"SUPERVISOR":"VENUE_MANAGER";
        var request=h.request(s,id);
        h.event(s,level==1?"request.sla_breached":"request.escalated",id,
            Map.of("level",level,"notifyRole",role,"department",request.get("department"),
                "priority",request.get("priority"),"requestTypeId",request.get("request_type_id"),
                "dueAt",((Timestamp)request.get("due_at")).toInstant().toString()));
        h.audit(s,null,level==1?"REQUEST_SLA_BREACHED":"REQUEST_ESCALATED",id,"LEVEL_"+level);
        h.notifyRole(s,id,role,"Overdue service request, level "+level,"sla"+level);
        if(level==1) afterCommit(()->h.metrics.counter("sla_breach_total").increment());
        return true;
    }
    public void sweep(Scope s) {
        var rows=h.rows(s,"and r.status in "+OPEN+" order by r.id");
        for(var r:rows) {
            int level=(int)r.get("escalation_level");
            if(level<2 && ((Timestamp)r.get("due_at")).before(h.now())) escalate(s,(UUID)r.get("id"),level+1);
        }
        afterCommit(()->counts.computeIfAbsent(s,k->h.metrics.gauge("request_open_gauge",
            io.micrometer.core.instrument.Tags.of("tenant",k.tenant().toString(),"venue",k.venue().toString()),new AtomicInteger()))
            .set(rows.size()));
    }
    public Map<String,Object> board(User u,String department,boolean breachedOnly) {
        u.supervisor();
        var rows=new ArrayList<Map<String,Object>>();
        int soon=0,late=0,free=0;
        for(var r:h.rows(u.scope(),"and r.status in "+OPEN+" order by r.due_at")) {
            boolean breached=r.get("sla_breached_at")!=null;
            if((department!=null && !department.equals(r.get("department"))) || (breachedOnly && !breached)) continue;
            var left=Duration.between(h.clock.instant(),((Timestamp)r.get("due_at")).toInstant());
            if(!left.isNegative() && left.toMinutes()<10) soon++;
            if(breached) late++;
            if(r.get("assigned_to")==null) free++;
            var row=Hotel.summary(r);
            row.put("type",r.get("type_name"));
            row.put("assignedTo",r.get("worker"));
            row.put("remainingMinutes",Math.floorDiv(left.getSeconds(),60));
            row.put("level",(int)r.get("escalation_level")==2?"ESCALATED_2":breached?"BREACHED":"NONE");
            rows.add(row);
        }
        return Map.of("rows",rows,"tiles",Map.of("open",rows.size(),"dueSoon",soon,"breached",late,"unassigned",free));
    }
}
