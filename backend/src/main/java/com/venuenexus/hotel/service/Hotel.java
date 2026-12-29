package com.venuenexus.hotel.service;

import java.util.*;
import java.time.*;
import java.sql.Timestamp;
import org.springframework.jdbc.core.*;
import org.springframework.transaction.annotation.Transactional;
import static com.venuenexus.hotel.service.Hotel.*;

import com.venuenexus.audit.model.*;
import com.venuenexus.audit.service.AuditLogService;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.transaction.support.*;

public class Hotel {
    public record Scope(UUID tenant, UUID venue) {}
    public record User(Scope scope, UUID id, String role) {
        public boolean guest() { return role.equals("CUSTOMER"); }
        public void require(boolean condition) { check(condition,403,"FORBIDDEN"); }
        public void supervisor() { require(Set.of("SUPERVISOR","TENANT_ADMIN","VENUE_MANAGER").contains(role)); }
        public void manager() { require(Set.of("TENANT_ADMIN","VENUE_MANAGER").contains(role)); }
    }
    public static class Problem extends RuntimeException {
        public final int status;
        public Problem(int status,String code) { super(code); this.status=status; }
    }
    public static void check(boolean ok,int status,String code) {
        if (!ok) throw new Problem(status,code);
    }
    public static void changed(int n) { check(n==1,409,"ALREADY_HANDLED"); }
    public static <T> T one(List<T> rows) {
        check(rows.size()==1,404,"NOT_FOUND");
        return rows.getFirst();
    }
    static void afterCommit(Runnable action) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) { action.run(); return; }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            public void afterCommit() { action.run(); }
        });
    }
    public final JdbcTemplate db;
    final Clock clock;
    final MeterRegistry metrics;
    private final AuditLogService audit;
    private final ObjectMapper json;
    Hotel(JdbcTemplate db, Clock clock, MeterRegistry metrics, AuditLogService audit,ObjectMapper json) {
        this.db=db; this.clock=clock; this.metrics=metrics; this.audit=audit; this.json=json;
    }
    public Timestamp now() { return Timestamp.from(clock.instant()); }
    public String encode(Object value) {
        try { return json.writeValueAsString(value); }
        catch (Exception ex) { throw new IllegalStateException(ex); }
    }
    void event(Scope s,String type,UUID id,Map<String,Object> data) {
        publish(s,type,id,data,UUID.randomUUID());
    }
    void ticket(Scope s,UUID id,Map<String,Object> t) {
        publish(s,"ticket.late",id,Map.of("department",t.get("department"),"orderId",t.get("order_id")),
            UUID.nameUUIDFromBytes(("ticket.late:"+id).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }
    private void publish(Scope s,String type,UUID id,Map<String,Object> data,UUID eventId) {
        var payload=new HashMap<>(data);

        String kind=type.split("\\.")[0];
        payload.put("eventId",eventId);
        payload.put("eventType",type);
        payload.put("tenantId",s.tenant);
        payload.put("venueId",s.venue);
        payload.put(kind+"Id",id);
        payload.put("occurredAt",clock.instant().toString());
        db.update("""
            insert into outbox_event(id,tenant_id,location_id,event_type,aggregate_type,aggregate_id,payload)
            values(?,?,?,?,?,?,?::jsonb) on conflict(id) do nothing
            """,eventId,s.tenant,s.venue,type,kind,id.toString(),encode(payload));
    }
    void notifyRole(Scope s,UUID id,String role,String text,String key) {
        db.update("""
            insert into notification(id,tenant_id,venue_id,audience,kind,ref_id,text,source_event_id)
            values(?,?,?,?,'NEEDS_REVIEW',?,?,?) on conflict(source_event_id) do nothing
            """,UUID.randomUUID(),s.tenant,s.venue,role,id,text,"hotel:"+id+":"+key);
    }
    public void audit(Scope s,UUID staff,String type,UUID id,String detail) {
        audit.record(AuditEvent.success(s.tenant,staff,AuditEventType.valueOf(type),UUID.randomUUID().toString(),
            null,Map.of("aggregateId",id.toString(),"venueId",s.venue.toString(),"action",detail)));
    }
    public static Map<String,Object> summary(Map<String,Object> r) {
        var row=new LinkedHashMap<String,Object>();
        row.put("requestId",r.get("id")); row.put("typeName",r.get("type_name"));
        row.put("assignedTeam",r.get("department")); row.put("dueAt",r.get("due_at"));
        row.put("slaBreached",r.get("sla_breached_at")!=null);
        if("CANCELLED".equals(r.get("status"))) row.put("cancellationReason",r.get("cancel_reason"));
        row.put("doneAt",r.get("done_at")); row.put("createdAt",r.get("created_at"));
        for(String key:List.of("room","note","version","priority","status")) row.put(key,r.get(key));
        return row;
    }
    public static final String OPEN="('NEW','ACCEPTED','IN_PROGRESS','REOPENED')";
    static final String SELECT="""
        select r.*,t.department,t.name as type_name,b.display_name as room,u.display_name as worker,
        case when r.status='CANCELLED' then (select x.reason from request_history x
            where x.request_id=r.id and x.tenant_id=r.tenant_id and x.to_status='CANCELLED'
            order by x.created_at desc limit 1) end as cancel_reason
        from service_request r join request_type t on t.id=r.request_type_id and t.tenant_id=r.tenant_id and t.venue_id=r.venue_id
        join resource b on b.id=r.resource_id and b.tenant_id=r.tenant_id and b.location_id=r.venue_id
        left join app_user u on u.id=r.assigned_to and u.tenant_id=r.tenant_id
        where r.tenant_id=? and r.venue_id=?
        """;
    public List<Map<String,Object>> rows(Scope s,String suffix,Object... args) {
        var params=new ArrayList<Object>(List.of(s.tenant,s.venue));
        Collections.addAll(params,args);
        return db.queryForList(SELECT+" "+suffix,params.toArray());
    }
    public Map<String,Object> request(Scope s,UUID id) { return one(rows(s,"and r.id=?",id)); }
}
