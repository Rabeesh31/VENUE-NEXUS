package com.venuenexus.hotel.service;

import java.util.*;
import java.time.*;
import java.sql.Timestamp;
import org.springframework.jdbc.core.*;
import org.springframework.transaction.annotation.Transactional;
import static com.venuenexus.hotel.service.Hotel.*;

import org.junit.jupiter.api.*;
import com.venuenexus.hotel.web.HotelApi;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import org.springframework.jdbc.datasource.*;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.concurrent.atomic.AtomicLong;
import static java.util.UUID.randomUUID;
import com.venuenexus.orders.service.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@EnabledIfEnvironmentVariable(named="VN_HOTEL_TEST_URL",matches="jdbc:postgresql:.*")
class HotelPostgresTest {
    @BeforeAll static void migrateDatabase() {
        org.flywaydb.core.Flyway.configure().dataSource(System.getenv("VN_HOTEL_TEST_URL"),
                System.getenv("PGUSER"),System.getenv("PGPASSWORD")).load().migrate();
    }
    final UUID tenant=randomUUID(),venue=randomUUID(),room=randomUUID(),type=randomUUID();
    final Scope scope=new Scope(tenant,venue);
    final User boss=new User(scope,randomUUID(),"SUPERVISOR");
    final User a=new User(scope,randomUUID(),"STAFF"), b=new User(scope,randomUUID(),"STAFF");
    final User guest=new User(scope,randomUUID(),"CUSTOMER");
    final HotelBridge bridge=mock(HotelBridge.class);
    final Clock clock=mock(Clock.class);
    Instant time=Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
    JdbcTemplate db;
    Hotel h;
    AssignmentService assignment;
    RequestWorkflowService flow;
    StayService stays;
    SlaService sla;
    UUID stay;
    StayService.Stay input;
    void run(Runnable body) {
        var ds=new DriverManagerDataSource(System.getenv("VN_HOTEL_TEST_URL"),System.getenv("PGUSER"),System.getenv("PGPASSWORD"));
        new TransactionTemplate(new DataSourceTransactionManager(ds)).executeWithoutResult(tx->{
            tx.setRollbackOnly();
            db=new JdbcTemplate(ds);
            when(clock.instant()).thenAnswer(i->time);
            h=new Hotel(db,clock,new io.micrometer.core.instrument.simple.SimpleMeterRegistry(),
                mock(com.venuenexus.audit.service.AuditLogService.class),new com.fasterxml.jackson.databind.ObjectMapper());
            AtomicLong seq=new AtomicLong();
            assignment=new AssignmentService(h,k->seq.incrementAndGet());
            flow=new RequestWorkflowService(h,assignment);
            stays=new StayService(h,bridge,flow,4);
            sla=new SlaService(h,15);
            UUID org=randomUUID();
            db.update("insert into tenant(id,name) values(?,'Hotel')",tenant);
            db.update("insert into organisation(id,tenant_id,name) values(?,?,'Org')",org,tenant);
            db.update("insert into location(id,tenant_id,organisation_id,name) values(?,?,?,'Hotel')",venue,tenant,org);
            db.update("insert into location_setting(tenant_id,location_id) values(?,?)",tenant,venue);
            db.update("insert into resource(id,tenant_id,location_id,resource_code,display_name,resource_type) values(?,?,?,'204','Room 204','ROOM')",room,tenant,venue);
            db.update("insert into resource_type_config values(?,'ROOM',true,'{\"requests\":true}')",tenant);
            for(User worker:List.of(a,b,boss)) {
                db.update("insert into app_user(id,tenant_id,location_id,email,password_hash,display_name,role) values(?,?,?,?,'test','Agent',?)",
                    worker.id(),tenant,venue,worker.id()+"@example.test",worker.role());
                db.update("insert into staff_department(tenant_id,user_id,department) values(?,?,'Housekeeping')",tenant,worker.id());
            }
            db.update("insert into request_type(id,tenant_id,venue_id,code,name,department,sla_minutes) values(?,?,?,'T','Towels','Housekeeping',5)",type,tenant,venue);
            when(bridge.issue(eq(scope),any())).thenReturn(new HotelBridge.Issued("123456","a".repeat(64)));
            db.execute("set local role venue_nexus_app");
            db.queryForObject("select set_config('app.tenant_id',?,true)",String.class,tenant.toString());
            input=new StayService.Stay(room,"Guest",null,time.minusSeconds(60),time.plusSeconds(86400));
            stay=(UUID)stays.create(boss,input).get("stayId");
            session(guest.id());
            body.run();
        });
    }
    void session(UUID id) {
        db.update("""
            insert into customer_session(id,tenant_id,venue_id,resource_id,mobile_hash,state,expires_at,session_kind,stay_id)
            values(?,?,?,?,?,'ACTIVE',?,'STAY',?)
            """,id,tenant,venue,room,id.toString(),Timestamp.from(time.plusSeconds(86400)),stay);
    }
    UUID create(String key) { return flow.create(guest,key,new RequestWorkflowService.Input(type,"Towels")); }
    int events(String name) {
        return db.queryForObject("select count(*) from outbox_event where tenant_id=? and event_type=?",Integer.class,tenant,name);
    }
    void progress(UUID id,String... actions) {
        for(String action:actions) flow.action(a,id,action,null);
    }
    void fails(String code,Runnable r) { assertEquals(code,assertThrows(Problem.class,r::run).getMessage()); }

    @Test void receptionSearchRequestsAndCheckout() { run(()->{
        assertTrue(stays.availableRooms(boss,"204").isEmpty());
        fails("FORBIDDEN",()->stays.availableRooms(a,""));
        fails("NOT_FOUND",()->stays.requests(boss,randomUUID()));
        UUID id=create("room");
        assertEquals(1,stays.requests(boss,stay).size());
        stays.end(boss,stay);
        assertEquals("STAY_ENDED",summary(h.request(scope,id)).get("cancellationReason"));
        assertEquals(1,stays.availableRooms(boss,"204").size());
        assertTrue(stays.availableRooms(boss,"205").isEmpty());
        assertEquals(1,stays.requests(boss,stay).size());
    }); }
    @Test void customWindowAndExpiredStay() { run(()->{
        assignment.availability(a,true);
        flow=new RequestWorkflowService(h,assignment,5);
        UUID id=create("fast"); progress(id,"accept","start","complete");
        time=time.plusSeconds(299); flow.confirmDue(scope);
        assertEquals("DONE",h.request(scope,id).get("status"));
        time=time.plusSeconds(1);
        fails("INVALID_REQUEST_TRANSITION",()->flow.action(guest,id,"reopen",null));
        flow.confirmDue(scope);
        assertEquals("CONFIRMED",h.request(scope,id).get("status"));
        UUID late=create("late"); progress(late,"accept","start");
        time=time.plusSeconds(86400);
        fails("ALREADY_HANDLED",()->progress(late,"complete"));
        stays.expire(scope);
        assertEquals("CANCELLED",h.request(scope,late).get("status"));
    }); }
    @Test void fallbackOnlyWhenVenueHasNoRule() { run(()->{
        var counter=new AtomicLong();
        var configured=new AssignmentService(h,k->counter.incrementAndGet(),"ROUND_ROBIN");
        assignment.availability(a,true);
        configured.choose(scope,"Housekeeping");
        assertEquals(0,counter.get());
        db.update("delete from location_setting where tenant_id=? and location_id=?",tenant,venue);
        assertEquals(a.id(),configured.choose(scope,"Housekeeping"));
        assertEquals(1,counter.get());
    }); }
    @Test void guestCancellationAndDisabledType() { run(()->{
        var first=create("new");
        flow.action(guest,first,"cancel",null);
        assertEquals("CANCELLED",h.request(scope,first).get("status"));
        assignment.availability(a,true);
        var second=create("accepted"); progress(second,"accept");
        flow.action(guest,second,"cancel",null);
        time=time.plusSeconds(350); sla.sweep(scope);
        assertEquals(0,events("request.sla_breached"));
        db.update("update request_type set active=false where id=?",type);
        fails("REQUEST_TYPE_INACTIVE",()->create("off"));
        assertEquals(first,create("new"));
    }); }
    @Test void htl01And08() { run(()->{
        fails("ROOM_OCCUPIED",()->stays.create(boss,input));
        stays.openVerifiedSession(scope,stay);
        verify(bridge).createGuestSession(scope,stay,room);
        for(int i=0;i<3;i++) session(randomUUID());
        fails("STAY_SESSION_LIMIT",()->stays.openVerifiedSession(scope,stay));
        assertEquals(1,events("stay.created"));
    }); }
    @Test void htl03Expiry() { run(()->{
        var id=create("a"); time=time.plusSeconds(86401); stays.expire(scope); stays.expire(scope);
        verify(bridge).revokeByStay(scope,stay);
        assertEquals("CANCELLED",h.request(scope,id).get("status"));
        assertEquals(1,events("stay.ended"));
    }); }
    @Test void htl04Replay() { run(()->{
        assertEquals(create("a"),create("a"));
        assertEquals(1,events("request.created"));
        fails("IDEMPOTENCY_CONFLICT",()->flow.create(guest,"a",new RequestWorkflowService.Input(type,"Other")));
    }); }
    @Test void htl05And06() { run(()->{
        UUID id=create("a");
        var other=new User(scope,randomUUID(),"CUSTOMER"); session(other.id());
        fails("NOT_FOUND",()->flow.action(other,id,"cancel",null));
        fails("NOT_FOUND",()->h.request(new Scope(randomUUID(),venue),id));
        var view=new User(scope,guest.id(),"VIEW");
        assertEquals(stay,flow.session(view,false));
        fails("FORBIDDEN",()->flow.create(view,"b",new RequestWorkflowService.Input(type,null)));
        db.update("update customer_session set state='REVOKED' where id=?",guest.id());
        fails("STAY_NOT_ACTIVE",()->create("b"));
        stays.end(boss,stay);
        fails("STAY_NOT_ACTIVE",()->create("c"));
    }); }
    @Test void htl07ReopenAndConfirm() { run(()->{
        assignment.availability(a,true);
        var id=create("a"); progress(id,"accept","start","complete");
        flow.action(guest,id,"reopen",null);
        assertEquals("ACCEPTED",h.request(scope,id).get("status"));
        progress(id,"start","complete"); flow.action(guest,id,"confirm",null);
        var second=create("b"); progress(second,"accept","start","complete");
        time=time.plusSeconds(1800);
        fails("INVALID_REQUEST_TRANSITION",()->flow.action(guest,second,"reopen",null));
        flow.confirmDue(scope);
        for(UUID key:List.of(id,second)) assertEquals("CONFIRMED",h.request(scope,key).get("status"));
    }); }
    @Test void htl11AllStates() { run(()->{
        for(var status:List.of("NEW","ACCEPTED","IN_PROGRESS","REOPENED","DONE","CONFIRMED","CANCELLED")) {
            var id=create(status);
            db.update("update service_request set status=?,done_at=? where id=?",status,status.equals("DONE")?h.now():null,id);
        }
        stays.end(boss,stay);
        assertEquals(4,db.queryForObject("select count(*) from request_history where tenant_id=? and reason='STAY_ENDED' and actor_type='SYSTEM'",Integer.class,tenant));
        assertEquals(1,h.rows(scope,"and r.status='DONE'").size());
        time=time.plusSeconds(1900); flow.confirmDue(scope);
        assertEquals(2,h.rows(scope,"and r.status='CONFIRMED'").size());
    }); }
    @Test void asg01() { run(()->{
        assignment.availability(a,true); assignment.availability(b,true);
        UUID first=create("a"), second=create("b");
        assertNotEquals(h.request(scope,first).get("assigned_to"),h.request(scope,second).get("assigned_to"));
        db.update("update location_setting set assignment_rule='ROUND_ROBIN' where tenant_id=?",tenant);
        var x=assignment.choose(scope,"Housekeeping");
        assertNotEquals(x,assignment.choose(scope,"Housekeeping"));
        assertEquals(x,assignment.choose(scope,"Housekeeping"));
        assertNull(assignment.choose(scope,"Maintenance"));
        assignment.availability(b,false);
        fails("STAFF_UNAVAILABLE",()->assignment.reassign(boss,first,b.id(),0));
        assignment.reassign(boss,first,a.id(),0);
        fails("ALREADY_HANDLED",()->flow.action(a,first,"accept",0L));
    }); }
    @Test void assignmentHistoryKeepsTheActorAndBreaksLoadTies() { run(()->{
        assignment.availability(a,true);
        UUID first=create("first");
        time=time.plusSeconds(1);
        assignment.availability(b,true);
        UUID second=create("second");
        assertEquals(a.id(),assignment.choose(scope,"Housekeeping"));
        assertEquals("SYSTEM",db.queryForObject("""
            select actor_type from request_history where request_id=? and reason=?
            """,String.class,first,"ASSIGNED:"+a.id()));
        time=time.plusSeconds(1);
        assignment.reassign(boss,second,a.id(),0);
        assertEquals(boss.id(),db.queryForObject("""
            select actor_id from request_history where request_id=? and reason=? and actor_type='STAFF'
            """,UUID.class,second,"ASSIGNED:"+a.id()));
    }); }
    @Test void actualHotelRowsAreTenantIsolatedWithoutApplicationFilters() { run(()->{
        UUID id=create("tenant");
        db.queryForObject("select set_config('app.tenant_id',?,true)",String.class,randomUUID().toString());
        assertEquals(0,db.queryForObject("select count(*) from stay where id=?",Integer.class,stay));
        assertEquals(0,db.queryForObject("select count(*) from request_history where request_id=?",Integer.class,id));
        assertEquals(0,db.update("update service_request set priority='HIGH' where id=?",id));
        db.queryForObject("select set_config('app.tenant_id',?,true)",String.class,tenant.toString());
        assertEquals("NORMAL",h.request(scope,id).get("priority"));
    }); }
    @Test void asg02Retry() { run(()->{
        var id=create("a"); assignment.retry(scope);
        assertEquals(1,events("request.unassigned"));
        assignment.availability(a,true); assignment.retry(scope);
        assertEquals(a.id(),h.request(scope,id).get("assigned_to"));
        progress(id,"accept","start");
        fails("INVALID_REQUEST_TRANSITION",()->flow.action(guest,id,"cancel",null));
    }); }
    @Test void phase5ActionsAreScopedAndReplaySafe() { run(()->{
        var id=create("rules");
        var other=new Scope(randomUUID(),venue);
        assertFalse(flow.raisePriority(other,id));
        assertFalse(assignment.assignDepartment(other,id,"Housekeeping"));
        fails("FORBIDDEN",()->flow.raisePriority(a,id,0));
        assertFalse(assignment.assignDepartment(scope,id,"Housekeeping"));
        assignment.availability(a,true);
        fails("RULE_ACTION_NOT_ALLOWED",()->assignment.assignDepartment(scope,id,"Maintenance"));
        assertTrue(assignment.assignDepartment(scope,id,"Housekeeping"));
        assertFalse(assignment.assignDepartment(scope,id,"Housekeeping"));
        assertTrue(flow.raisePriority(scope,id));
        assertFalse(flow.raisePriority(scope,id));
        assertEquals(2L,h.request(scope,id).get("version"));
        assertEquals(a.id(),h.request(scope,id).get("assigned_to"));
        time=time.plusSeconds(301);
        assertTrue(sla.escalate(scope,id,1));
        sla.sweep(scope);
        assertEquals(1,events("request.sla_breached"));
        assertEquals(1,events("request.assigned"));
        assertEquals(2,db.queryForObject("""
            select count(*) from outbox_event where tenant_id=? and aggregate_id=?
            and payload->>'eventId'=id::text and payload->>'eventType'=event_type
            and payload->>'requestId'=aggregate_id and payload->>'venueId'=location_id::text
            and payload->>'tenantId'=tenant_id::text and payload->>'requestTypeId'=? and
            ((event_type='request.created' and payload->>'priority'='NORMAL')
             or (event_type='request.sla_breached' and payload->>'priority'='HIGH'))
            """,Integer.class,tenant,id.toString(),type.toString()));
        var closed=create("cancelled");
        flow.action(guest,closed,"cancel",null);
        assertFalse(flow.raisePriority(scope,closed));
        assertFalse(assignment.assignDepartment(scope,closed,"Housekeeping"));
    }); }
    @Test void expiryStopsAutomationBeforeTheNextSweep() { run(()->{
        var id=create("expired");
        assignment.availability(a,true);
        time=time.plusSeconds(86401);
        assignment.retry(scope);
        assertFalse(flow.raisePriority(scope,id));
        assertFalse(assignment.assignDepartment(scope,id,"Housekeeping"));
        assertFalse(sla.escalate(scope,id,1));
        assertNull(h.request(scope,id).get("assigned_to"));
        assertEquals(0,events("request.sla_breached"));
    }); }
    @Test void sla01To03() { run(()->{
        assignment.availability(a,true);
        var id=create("a");
        assertFalse(sla.escalate(scope,id,1));
        time=time.plusSeconds(301); sla.sweep(scope);
        assertFalse(sla.escalate(scope,id,1)); assertFalse(sla.escalate(scope,id,2));
        time=time.plusSeconds(900); sla.sweep(scope); sla.sweep(scope);
        assertEquals(1,events("request.sla_breached")); assertEquals(1,events("request.escalated"));
        assertEquals(2,db.queryForObject("select count(*) from notification where ref_id=?",Integer.class,id));
        assertEquals(2,h.request(scope,id).get("escalation_level"));
        assertTrue(sla.board(boss,null,true).toString().contains("ESCALATED_2"));
    }); }
    @Test void httpGuestAndReadOnly() { run(()->{
        var access=mock(OrderAccess.class);
        var mvc=MockMvcBuilders.standaloneSetup(new HotelApi(h,access,stays,assignment,flow,sla)).build();
        var venueScope=new Orders.Scope(tenant,venue);
        when(access.current()).thenReturn(new Orders.Caller(venueScope,Orders.Actor.CUSTOMER,guest.id(),
                false,Set.of(),false,Set.of()));
        try {
            assignment.availability(a,true);
            String path="/api/v1/customer/requests";
            mvc.perform(get("/api/v1/customer/service-catalog")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Towels"));
            mvc.perform(post(path).header("Idempotency-Key","http").contentType("application/json")
                .content(h.encode(Map.of("requestTypeId",type,"note","Towels"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("NEW"));
            UUID id=create("http");
            when(access.current()).thenReturn(new Orders.Caller(venueScope,Orders.Actor.CUSTOMER,guest.id(),
                    true,Set.of(),false,Set.of()));
            mvc.perform(get(path+"/"+id)).andExpect(status().isOk()).andExpect(jsonPath("$.typeName").value("Towels"))
                .andExpect(jsonPath("$.history.length()").value(1))
                .andExpect(jsonPath("$.history[0].reason").value("CREATE"));
            mvc.perform(post(path+"/"+id+"/cancel")).andExpect(status().isForbidden());
            var other=randomUUID(); session(other);
            when(access.current()).thenReturn(new Orders.Caller(venueScope,Orders.Actor.CUSTOMER,other,
                    false,Set.of(),false,Set.of()));
            mvc.perform(get(path+"/"+id)).andExpect(status().isNotFound());
        } catch(Exception e) { throw new AssertionError(e); }
    }); }
    @Test void httpStaffTasksAndPermissions() { run(()->{
        var access=mock(OrderAccess.class);
        var mvc=MockMvcBuilders.standaloneSetup(new HotelApi(h,access,stays,assignment,flow,sla)).build();
        when(access.current()).thenReturn(new Orders.Caller(new Orders.Scope(tenant,venue),Orders.Actor.STAFF,
            a.id(),false,Set.of(),false,Set.of("Housekeeping")));
        var ctx=org.springframework.security.core.context.SecurityContextHolder.getContext();
        ctx.setAuthentication(new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
            a.id(),null,org.springframework.security.core.authority.AuthorityUtils.createAuthorityList("ROLE_STAFF")));
        try {
            var id=create("http");
            String path="/api/v1/staff/tasks";
            mvc.perform(get("/api/v1/staff/availability")).andExpect(jsonPath("$.onDuty").value(false));
            mvc.perform(get("/api/v1/staff/requests/"+id)).andExpect(status().isForbidden());
            mvc.perform(get("/api/v1/staff/stays/"+stay+"/requests")).andExpect(status().isForbidden());
            mvc.perform(get(path)).andExpect(status().isOk()).andExpect(jsonPath("$.tasks[0].unassigned").value(true));
            mvc.perform(get("/api/v1/staff/sla/board")).andExpect(status().isForbidden());
            mvc.perform(put("/api/v1/staff/availability").contentType("application/json").content("{\"onDuty\":true}"))
                .andExpect(status().isOk());
            mvc.perform(post(path+"/"+id+"/accept")).andExpect(status().isOk());
            mvc.perform(get("/api/v1/staff/availability")).andExpect(jsonPath("$.onDuty").value(true));
            assertEquals(a.id(),h.request(scope,id).get("assigned_to"));
            db.update("update location set timezone='Asia/Kolkata' where id=?",venue);
            time=Instant.parse("2026-12-29T18:29:00Z");
            db.update("update stay set check_in_at=?,check_out_at=? where id=?",
                Timestamp.from(time.minusSeconds(600)),Timestamp.from(time.plusSeconds(600)),stay);
            progress(id,"start","complete");
            mvc.perform(get(path)).andExpect(jsonPath("$.tasks.length()").value(1));
            time=time.plusSeconds(60);
            mvc.perform(get(path)).andExpect(jsonPath("$.tasks.length()").value(0));
        } catch(Exception e) { throw new AssertionError(e); }
        finally { org.springframework.security.core.context.SecurityContextHolder.clearContext(); }
    }); }
    @Test void hotelEventDeliveryAndRetry() { run(()->{
        var producer=new org.apache.kafka.clients.producer.MockProducer<String,String>(true,null,
            new org.apache.kafka.common.serialization.StringSerializer(),
            new org.apache.kafka.common.serialization.StringSerializer());
        var relay=new HotelEventRelay(h,bridge,producer,"stays","requests","tickets");
        UUID id=create("delivery");
        relay.publish(scope);
        assertEquals(3,producer.history().size());
        assertEquals(2,producer.history().stream().filter(e->e.topic().equals("requests")).count());
        assertTrue(producer.history().stream().allMatch(e->e.headers().lastHeader("X-Event-Id")!=null));
        relay.publish(scope);
        assertEquals(3,producer.history().size());
        flow.action(guest,id,"cancel",null);
        producer.close();
        relay.publish(scope);
        assertEquals("FAILED",db.queryForObject("""
            select status from outbox_event where tenant_id=? and event_type='request.status_changed'
            """,String.class,tenant));
    }); }
    @Test void lateTicketOnlyOnce() { run(()->{
        UUID order=randomUUID();
        db.update("insert into customer_order(id,tenant_id,venue_id,session_id,total_paise,idempotency_key) values(?,?,?,?,100,'a')",order,tenant,venue,guest.id());
        db.update("insert into department_ticket(tenant_id,venue_id,order_id,department,resource_name,created_at) values(?,?,?,'Kitchen','204',?)",
            tenant,venue,order,Timestamp.from(time.minusSeconds(601)));
        var jobs=new HotelJobs(h,bridge,stays,assignment,flow,sla,10);
        jobs.lateTickets(scope); jobs.lateTickets(scope);
        assertEquals(1,events("ticket.late"));
    }); }
}
