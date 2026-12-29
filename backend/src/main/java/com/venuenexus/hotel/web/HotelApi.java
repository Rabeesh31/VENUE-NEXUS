package com.venuenexus.hotel.web;

import com.venuenexus.hotel.service.*;

import java.util.*;
import java.time.*;
import java.sql.Timestamp;
import org.springframework.jdbc.core.*;
import org.springframework.transaction.annotation.Transactional;
import static com.venuenexus.hotel.service.Hotel.*;

import com.venuenexus.orders.service.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

@RestController
@RequestMapping("/api/v1")
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name="nexus.hotel.enabled",havingValue="true")
@Transactional
public class HotelApi {
    private final Hotel h;
    private final OrderAccess access;
    private final StayService stays;
    private final AssignmentService assignment;
    private final RequestWorkflowService flow;
    private final SlaService sla;

    @org.springframework.beans.factory.annotation.Autowired(required=false)
    private HotelSessionService live;

    public HotelApi(Hotel h,@org.jspecify.annotations.Nullable OrderAccess access,StayService stays,AssignmentService assignment,RequestWorkflowService flow,SlaService sla) {
        this.h=h; this.access=access; this.stays=stays; this.assignment=assignment; this.flow=flow; this.sla=sla;
    }
    @ExceptionHandler(Problem.class)
    public ResponseEntity<?> error(Problem e) {
        return ResponseEntity.status(e.status).body(Map.of("code",e.getMessage(),"message",
            "ALREADY_HANDLED".equals(e.getMessage())?"Already handled by someone else.":e.getMessage()));
    }
    private User caller(boolean guest) {
        if(live!=null) {
            var attributes=(org.springframework.web.context.request.ServletRequestAttributes)
                org.springframework.web.context.request.RequestContextHolder.currentRequestAttributes();
            return live.caller(guest,attributes.getRequest().getParameter("venueId"));
        }
        check(access!=null,403,"FORBIDDEN");
        Orders.Caller c;
        try { c=access.current(); }
        catch(Orders.Failure e) { throw new Problem(e.http,e.code); }
        Scope s=new Scope(c.scope().tenantId(),c.scope().venueId());
        if(guest) {
            check(c.actor()==Orders.Actor.CUSTOMER,403,"FORBIDDEN");
            return new User(s,c.id(),c.readOnly()?"VIEW":"CUSTOMER");
        }
        check(c.actor()==Orders.Actor.STAFF,403,"FORBIDDEN");
        var role=one(h.db.queryForList("""
            select role from app_user where tenant_id=? and id=? and status='ACTIVE'
            and (location_id=? or role='TENANT_ADMIN') and role in ('STAFF','SUPERVISOR','VENUE_MANAGER','TENANT_ADMIN')
            """,String.class,s.tenant(),c.id(),s.venue()));
        var auth=org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        var principal=com.venuenexus.security.ScopeContext.get();
        check(principal.isPresent()?principal.get().roles().contains(role):
            auth!=null && auth.getAuthorities().stream().anyMatch(a->a.getAuthority().equals("ROLE_"+role)),403,"FORBIDDEN");
        return new User(s,c.id(),role);
    }
    @GetMapping("/staff/stays/available-rooms")
    public Object rooms(@RequestParam(defaultValue="") String q) { return stays.availableRooms(caller(false),q); }
    @GetMapping("/staff/stays/{id}/requests")
    public Object byStay(@PathVariable UUID id) { return stays.requests(caller(false),id); }
    @PostMapping("/staff/stays")
    public Object stay(@Valid @RequestBody StayService.Stay input) {
        return ResponseEntity.ok().cacheControl(org.springframework.http.CacheControl.noStore()).body(stays.create(caller(false),input));
    }
    @GetMapping("/staff/stays")
    public Object stays(@RequestParam(defaultValue="ACTIVE") String status) { return stays.list(caller(false),status); }
    @PostMapping("/staff/stays/{id}/end")
    public void end(@PathVariable UUID id) { stays.end(caller(false),id); }

    record Resource(@Pattern(regexp="TABLE|ROOM|COUNTER|SEAT|DESK|BED|EQUIPMENT|OTHER") @NotNull String resourceType,@NotNull Boolean enabled,
                    @NotNull Map<String,Boolean> capabilities) {}
    @PutMapping("/staff/resource-types")
    public void resource(@Valid @RequestBody Resource input) {
        var u=caller(false); u.manager();
        h.db.update("""
            insert into resource_type_config(tenant_id,resource_type,enabled,capabilities) values(?,?,?,?::jsonb)
            on conflict(tenant_id,resource_type) do update set enabled=excluded.enabled,capabilities=excluded.capabilities
            """,u.scope().tenant(),input.resourceType,input.enabled,h.encode(input.capabilities));
    }
    @GetMapping("/staff/resource-types")
    public Object resources() {
        var u=caller(false); u.manager();
        return h.db.queryForList("""
            select resource_type as "resourceType",enabled,capabilities::text as capabilities
            from resource_type_config where tenant_id=?
            """,u.scope().tenant()).stream().map(row->{
                try { row.put("capabilities",new com.fasterxml.jackson.databind.ObjectMapper().readTree((String)row.get("capabilities"))); }
                catch(java.io.IOException e) { throw new IllegalStateException(e); }
                return row;
            }).toList();
    }
    record Type(UUID requestTypeId,@NotBlank @Size(max=24) String code,@NotBlank @Size(max=60) String name,
                @NotBlank @Size(max=40) String department,@Positive int slaMinutes,@NotNull Boolean active,int sortOrder) {}
    @PostMapping("/staff/request-types")
    public Object add(@Valid @RequestBody Type t) {
        var u=caller(false); u.manager();
        UUID id=UUID.randomUUID();
        changed(h.db.update("""
            insert into request_type(id,tenant_id,venue_id,code,name,department,sla_minutes,active,sort_order)
            values(?,?,?,?,?,?,?,?,?) on conflict(venue_id,code) do nothing
            """,id,u.scope().tenant(),u.scope().venue(),t.code,t.name,t.department,t.slaMinutes,t.active,t.sortOrder));
        return Map.of("requestTypeId",id);
    }
    @PutMapping({"/staff/request-types","/staff/request-types/{id}"})
    public void edit(@PathVariable(required=false) UUID id,@Valid @RequestBody Type t) {
        var u=caller(false); u.manager();
        changed(h.db.update("""
            update request_type set code=?,name=?,department=?,sla_minutes=?,active=?,sort_order=?
            where tenant_id=? and venue_id=? and id=? and (department=? or not exists
            (select 1 from service_request r where r.request_type_id=request_type.id and r.status not in ('CONFIRMED','CANCELLED')))
            """,t.code,t.name,t.department,t.slaMinutes,t.active,t.sortOrder,u.scope().tenant(),u.scope().venue(),
            id==null?t.requestTypeId:id,t.department));
    }
    private Object types(User u,boolean active) {
        return h.db.queryForList("""
            select id as "requestTypeId",code,name,department,sla_minutes as "slaMinutes",active,sort_order as "sortOrder"
            from request_type where tenant_id=? and venue_id=? and (active or ?) order by sort_order,name
            """,u.scope().tenant(),u.scope().venue(),!active);
    }
    @GetMapping("/staff/request-types")
    public Object types() { var u=caller(false); u.manager(); return types(u,false); }
    @GetMapping("/customer/service-catalog")
    public Object catalog() { var u=caller(true); flow.session(u,true); return types(u,true); }
    @PostMapping("/customer/requests")
    public Object create(@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody RequestWorkflowService.Input input) {
        var u=caller(true);
        return detail(u,flow.create(u,key,input));
    }
    private Object detail(User u,UUID id) {
        var r=one(h.rows(u.scope(),"and r.id=? and r.session_id=?",id,u.id()));
        return withHistory(u,id,r);
    }
    @GetMapping("/staff/requests/{id}")
    public Object supervisorDetail(@PathVariable UUID id) {
        var u=caller(false); u.supervisor();
        var r=h.request(u.scope(),id);
        var row=withHistory(u,id,r);
        row.put("assignedTo",r.get("worker"));
        row.put("escalationLevel",r.get("escalation_level"));
        return row;
    }
    private Map<String,Object> withHistory(User u,UUID id,Map<String,Object> r) {
        var row=summary(r);
        row.put("history",h.db.queryForList("""
            select to_status as status,created_at as "createdAt",reason from request_history
            where tenant_id=? and request_id=? and coalesce(reason,'') not like 'ASSIGNED:%' order by created_at
            """,u.scope().tenant(),id));
        return row;
    }
    @GetMapping("/customer/requests")
    public Object requests() {
        var u=caller(true); flow.session(u,false);
        return h.rows(u.scope(),"and r.session_id=? order by r.created_at desc",u.id()).stream().map(Hotel::summary).toList();
    }
    @GetMapping("/customer/requests/{id}")
    public Object request(@PathVariable UUID id) {
        var u=caller(true); flow.session(u,false); return detail(u,id);
    }
    @PostMapping("/customer/requests/{id}/{action:cancel|confirm|reopen}")
    public Object guestAction(@PathVariable UUID id,@PathVariable String action,@RequestParam(required=false) Long version) {
        var u=caller(true); u.require(u.guest()); flow.action(u,id,action,version); return detail(u,id);
    }
    record Duty(@NotNull Boolean onDuty) {}
    @GetMapping("/staff/availability")
    public Object availability() {
        var u=caller(false);
        return Map.of("onDuty",h.db.queryForObject("""
            select exists(select 1 from staff_availability where tenant_id=? and user_id=? and on_duty)
            """,Boolean.class,u.scope().tenant(),u.id()));
    }
    @PutMapping("/staff/availability")
    public void duty(@Valid @RequestBody Duty duty) { assignment.availability(caller(false),duty.onDuty); }
    @GetMapping("/staff/tasks")
    public Object tasks(@RequestParam(defaultValue="") String status) {
        var u=caller(false);
        var tasks=h.rows(u.scope(),"""
            and (r.assigned_to=? or r.assigned_to is null) and exists(select 1 from staff_department d
            where d.tenant_id=r.tenant_id and d.user_id=? and d.department=t.department)
            and (r.status=? or (?='' and (r.status in ('NEW','ACCEPTED','IN_PROGRESS','REOPENED')
            or (r.status in ('DONE','CONFIRMED') and exists(
                select 1 from location l where l.tenant_id=r.tenant_id and l.id=r.venue_id
                and (r.done_at at time zone l.timezone)::date=(?::timestamptz at time zone l.timezone)::date
            ))))) order by r.due_at
            """,u.id(),u.id(),status,status,h.now()).stream().map(r->{
                var row=summary(r);
                row.put("taskId",r.get("id")); row.put("type",r.get("type_name"));
                row.put("assignedToMe",u.id().equals(r.get("assigned_to")));
                row.put("unassigned",r.get("assigned_to")==null);
                row.put("overdue",r.get("done_at")==null && !"CANCELLED".equals(r.get("status"))
                    && ((Timestamp)r.get("due_at")).before(h.now()));
                return row;
            }).toList();
        return Map.of("tasks",tasks);
    }
    @PostMapping("/staff/tasks/{id}/{action:accept|start|complete}")
    public void task(@PathVariable UUID id,@PathVariable String action,@RequestParam(required=false) Long version) {
        flow.action(caller(false),id,action,version);
    }
    record Target(@NotNull UUID userId,Long version) {}
    @PostMapping("/staff/requests/{id}/assign")
    public void assign(@PathVariable UUID id,@Valid @RequestBody Target target) {
        var u=caller(false); u.supervisor();
        assignment.reassign(u,id,target.userId,target.version==null?(Long)h.request(u.scope(),id).get("version"):target.version);
    }
    @GetMapping("/staff/requests/{id}/candidates")
    public Object candidates(@PathVariable UUID id) {
        var u=caller(false); u.supervisor();
        return assignment.candidates(u.scope(),(String)h.request(u.scope(),id).get("department"));
    }
    @PostMapping("/staff/requests/{id}/priority")
    public void priority(@PathVariable UUID id,@RequestParam long version) {
        flow.raisePriority(caller(false),id,version);
    }
    @GetMapping("/staff/sla/board")
    public Object board(@RequestParam(required=false) String department,@RequestParam(defaultValue="false") boolean breachedOnly) {
        return sla.board(caller(false),department,breachedOnly);
    }
}
