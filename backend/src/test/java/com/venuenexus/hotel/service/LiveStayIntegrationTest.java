package com.venuenexus.hotel.service;

import com.venuenexus.resource.qr.QrTokenService;
import com.venuenexus.stay.api.dto.VerifyStayResponse;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import java.util.*;
import java.time.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static com.venuenexus.hotel.service.Hotel.*;

@EnabledIfEnvironmentVariable(named="VN_LIVE_TEST_URL",matches="jdbc:postgresql:.*")
@AutoConfigureMockMvc
@SpringBootTest(properties={
    "nexus.hotel.enabled=true","nexus.hotel.live=true",
    "nexus.hotel.keycloak.enabled=true",
    "nexus.security.scan-context-signing-key=MTIzNDU2Nzg5MDEyMzQ1Njc4OTAxMjM0NTY3ODkwMTI=",
    "nexus.security.otp-pepper=test-only-stay-code-pepper-123456789",
    "SESSION_CREDENTIAL_SIGNING_KEY=test-only-session-signature-123456789",
    "ORDER_VIEW_SIGNING_KEY=test-only-order-view-signature-123456789",
    "spring.datasource.url=${VN_LIVE_TEST_URL}","spring.datasource.username=${PGUSER}",
    "spring.datasource.password=${PGPASSWORD}","spring.datasource.driver-class-name=org.postgresql.Driver",
    "spring.jpa.database-platform=org.hibernate.dialect.PostgreSQLDialect","spring.jpa.hibernate.ddl-auto=none",
    "spring.flyway.enabled=true"
})
class LiveStayIntegrationTest {
    @Autowired JdbcTemplate db;
    @Autowired StayVerificationService verification;
    @Autowired HotelSessionService sessions;
    @Autowired StayService stays;
    @Autowired MockMvc mvc;
    @MockitoBean StringRedisTemplate redis;
    @MockitoBean(name="keycloakJwtDecoder") org.springframework.security.oauth2.jwt.JwtDecoder decoder;
    final UUID tenant=UUID.randomUUID(),venue=UUID.randomUUID(),room=UUID.randomUUID(),staff=UUID.randomUUID();
    final User reception=new User(new Scope(tenant,venue),staff,"SUPERVISOR");
    String code,scan,qr;
    UUID stay;
    @BeforeAll static void migrate() {
        org.flywaydb.core.Flyway.configure().dataSource(System.getenv("VN_LIVE_TEST_URL"),
            System.getenv("PGUSER"),System.getenv("PGPASSWORD")).load().migrate();
    }
    @BeforeEach void fixture() {
        UUID org=UUID.randomUUID();
        db.update("insert into tenant(id,name) values(?,'Live test')",tenant);
        db.update("insert into organisation(id,tenant_id,name) values(?,?,'Reception')",org,tenant);
        db.update("insert into location(id,tenant_id,organisation_id,name) values(?,?,?,'Venue')",venue,tenant,org);
        db.update("insert into app_user(id,tenant_id,location_id,email,password_hash,display_name,role) values(?,?,?,?,'test','Reception','SUPERVISOR')",staff,tenant,venue,staff+"@example.test");
        db.update("insert into resource(id,tenant_id,location_id,resource_code,display_name,resource_type) values(?,?,?,'204','Room 204','ROOM')",room,tenant,venue);
        db.update("insert into resource_type_config values(?,'ROOM',true,'{\"requests\":true}')",tenant);
        var tokens=new QrTokenService();
        qr=tokens.generateToken();
        db.update("insert into resource_qr(resource_id,token_hash) values(?,?)",room,tokens.hash(qr));
        var created=stays.create(reception,new StayService.Stay(room,"Room guest",null,Instant.now().minusSeconds(60),Instant.now().plusSeconds(7200)));
        stay=(UUID)created.get("stayId"); code=(String)created.get("stayCode");
        scan=(String)((Map<?,?>)verification.resolve(qr)).get("scanContext");
    }
    VerifyStayResponse login() { return (VerifyStayResponse)verification.verify(scan,code); }
    @Test void verifiedStaffScopeAndExplicitPermissions() throws Exception {
        var builder=org.springframework.security.oauth2.jwt.Jwt.withTokenValue("staff").header("alg","RS256")
            .subject(staff.toString()).expiresAt(Instant.now().plusSeconds(120))
            .claim("roles",List.of("SUPERVISOR")).claim("tenant_id",tenant.toString())
            .claim("venue_ids",List.of(venue.toString()));
        when(decoder.decode("staff")).thenReturn(builder.build());
        mvc.perform(get("/api/v1/staff/stays").header("Authorization","Bearer staff"))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0].roomName").value("Room 204"));
        mvc.perform(get("/api/v1/staff/stays").param("venueId",UUID.randomUUID().toString()).header("Authorization","Bearer staff"))
            .andExpect(status().isForbidden());
        when(decoder.decode("limited")).thenReturn(builder.claim("permissions",List.of("TASK_WORK")).build());
        mvc.perform(get("/api/v1/staff/stays").header("Authorization","Bearer limited")).andExpect(status().isUnauthorized());
        assertTrue(com.venuenexus.security.ScopeContext.get().isEmpty());
    }
    @Test void parallelAttemptsLockAndRecover() throws Exception {
        String wrong=code.equals("000000")?"111111":"000000";
        try(var pool=Executors.newFixedThreadPool(3)) {
            var barrier=new CyclicBarrier(3);
            Callable<Integer> attempt=()->{
                barrier.await(10,TimeUnit.SECONDS);
                return assertThrows(Problem.class,()->verification.verify(scan,wrong)).status;
            };
            var results=pool.invokeAll(List.of(attempt,attempt,attempt));
            var statuses=new ArrayList<Integer>();
            for(var result:results) statuses.add(result.get());
            Collections.sort(statuses);
            assertEquals(List.of(401,401,423),statuses);
        }
        assertEquals(423,assertThrows(Problem.class,this::login).status);
        assertEquals(3,db.queryForObject("select failed_attempts from stay where id=?",Integer.class,stay));
        db.update("update stay set locked_until=now()-interval '1 second' where id=?",stay);
        assertEquals("ACTIVE",login().state());
        assertEquals(0,db.queryForObject("select failed_attempts from stay where id=?",Integer.class,stay));
    }
    @Test void sessionLimitHashesAndRevocation() {
        var first=login();
        for(int i=0;i<3;i++) login();
        assertEquals("STAY_SESSION_LIMIT",assertThrows(Problem.class,this::login).getMessage());
        assertEquals(4,db.queryForObject("select count(distinct mobile_hash) from customer_session where stay_id=? and mobile_enc is null",Integer.class,stay));
        stays.end(reception,stay);
        assertEquals(4,db.queryForObject("select count(*) from customer_session where stay_id=? and end_reason='REVOKED' and state='REVOKED'",Integer.class,stay));
        assertThrows(Problem.class,()->sessions.authenticate(first.sessionToken(),false));
    }
    @Test void revokedAndTamperedScansFail() {
        assertEquals(401,assertThrows(Problem.class,()->verification.verify("x"+scan,code)).status);
        db.update("update resource_qr set status='REVOKED',revoked_at=now() where resource_id=?",room);
        assertEquals(401,assertThrows(Problem.class,this::login).status);
    }
    @Test void idleExpiryBlocksRenewal() {
        var response=login();
        db.update("update customer_session set expires_at=now()-interval '1 minute' where id=?",response.sessionId());
        assertThrows(Problem.class,()->sessions.authenticate(response.sessionToken(),false));
        sessions.expireIdle();
        assertEquals("IDLE",db.queryForObject("select end_reason from customer_session where id=?",String.class,response.sessionId()));
    }
    @Test void publicHttpToRequestAndReadOnlyAfterCheckout() throws Exception {
        mvc.perform(post("/api/v1/public/qr/resolve").contentType("application/json").content("{\"qrToken\":\""+qr+"\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.scanContext").exists());
        var body=mvc.perform(post("/api/v1/public/stays/verify").contentType("application/json")
            .content("{\"scanContext\":\""+scan+"\",\"stayCode\":\""+code+"\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.state").value("ACTIVE")).andReturn().getResponse().getContentAsString();
        var json=new com.fasterxml.jackson.databind.ObjectMapper().readTree(body);
        String bearer="Bearer "+json.get("sessionToken").asText();
        String sid=json.get("sessionId").asText();
        UUID type=UUID.randomUUID();
        db.update("insert into request_type(id,tenant_id,venue_id,code,name,department,sla_minutes) values(?,?,?,'T','Towels','HOUSEKEEPING',5)",type,tenant,venue);
        String path="/api/v1/customer/requests";
        mvc.perform(post(path).header("Authorization",bearer).header("Idempotency-Key","test").contentType("application/json")
            .content("{\"requestTypeId\":\""+type+"\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("NEW"));
        stays.end(reception,stay);
        mvc.perform(get(path).header("Authorization",bearer)).andExpect(status().isUnauthorized());
        var key=new javax.crypto.spec.SecretKeySpec("test-only-order-view-signature-123456789".getBytes(java.nio.charset.StandardCharsets.UTF_8),"HmacSHA256");
        String view="Bearer "+io.jsonwebtoken.Jwts.builder().claim("typ","order_view").id(sid+":ov")
            .claim("tid",tenant.toString()).claim("sid",sid).expiration(Date.from(Instant.now().plusSeconds(300)))
            .signWith(key,io.jsonwebtoken.Jwts.SIG.HS256).compact();
        when(redis.hasKey("nexus:s2:session:order-view:revoked:"+sid+":ov")).thenReturn(false);
        mvc.perform(get(path).header("Authorization",view)).andExpect(status().isOk())
            .andExpect(jsonPath("$[0].cancellationReason").value("STAY_ENDED"));
        mvc.perform(post(path).header("Authorization",view)).andExpect(status().isUnauthorized());
    }
}
