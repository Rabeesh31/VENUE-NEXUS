package com.venuenexus.hotel.service;

import static com.venuenexus.hotel.service.Hotel.*;
import java.time.*;
import java.util.*;
import java.sql.Timestamp;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import com.venuenexus.stay.service.StayCodeService;
import com.venuenexus.stay.api.dto.VerifyStayResponse;
import com.venuenexus.security.ScopeContext;
import com.venuenexus.security.context.CurrentStaff;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import io.jsonwebtoken.Jwts;
import javax.crypto.spec.SecretKeySpec;

/** STAY-only session adapter for V007 / V022. All app-role queries are tenant scoped. */
@org.springframework.stereotype.Service
@ConditionalOnProperty(name={"nexus.hotel.enabled","nexus.hotel.live"},havingValue="true")
public class HotelSessionService implements HotelBridge, com.venuenexus.security.filter.CustomerSessionAuthenticationFilter.StayTokenVerifier {
    final Hotel h;
    final TransactionTemplate tx;
    final StayCodeService codes;
    private final Duration idle, absolute;
    private final SecretKeySpec key, view;
    private final StringRedisTemplate redis;
    @Value("${nexus.hotel.keycloak.enabled:false}") private boolean keycloak;

    public HotelSessionService(Hotel h, PlatformTransactionManager manager, StayCodeService codes,
            StringRedisTemplate redis, @Value("${SESSION_CREDENTIAL_SIGNING_KEY:${NEXUS_SESSION_SIGNING_KEY:}}") String secret,
            @Value("${nexus.session.order-view-signing-key:${ORDER_VIEW_SIGNING_KEY}}") String viewSecret,
            @Value("${nexus.session.idle-timeout-minutes:15}") int idleMinutes,
            @Value("${nexus.session.absolute-timeout-hours:6}") int hours) {
        this.h=h; this.codes=codes; this.redis=redis;
        tx=new TransactionTemplate(manager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        if(secret.equals(viewSecret) || idleMinutes<1 || hours<1) throw new IllegalStateException("Invalid hotel session configuration");
        idle=Duration.ofMinutes(idleMinutes); absolute=Duration.ofHours(hours);
        key=signingKey(secret); view=signingKey(viewSecret);
    }
    private static SecretKeySpec signingKey(String s) {
        byte[] bytes=s.getBytes(StandardCharsets.UTF_8);
        if(s.isBlank() || bytes.length<32) throw new IllegalStateException("Session key too short");
        return new SecretKeySpec(bytes,"HmacSHA256");
    }
    void bind(UUID tenant) {
        if(!org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive())
            throw new IllegalStateException("Tenant scope requires a transaction");
        h.db.queryForObject("select set_config('app.tenant_id',?,true)",String.class,tenant.toString());
        h.db.queryForObject("select set_config('app.role','TENANT',true)",String.class);
    }
    public User caller(boolean guest,String selected) {
        var auth=SecurityContextHolder.getContext().getAuthentication();
        check(auth!=null && auth.isAuthenticated(),403,"FORBIDDEN");
        if(guest) {
            check(auth.getPrincipal() instanceof User,403,"FORBIDDEN");
            var u=(User)auth.getPrincipal();
            check(u.guest() || u.role().equals("VIEW"),403,"FORBIDDEN");
            bind(u.scope().tenant());
            return u;
        }
        var scoped=ScopeContext.get().orElse(null);
        var local=CurrentStaff.current().orElse(null);
        check(!keycloak || scoped!=null,403,"FORBIDDEN");
        check((scoped==null)!=(local==null),403,"FORBIDDEN");
        UUID id=scoped!=null?scoped.userId():local.userId();
        UUID tenant=scoped!=null?scoped.tenantId():local.tenantId();
        check(tenant!=null && auth.getName().equals(id.toString()),403,"FORBIDDEN");
        UUID venue;
        try {
            venue=selected!=null?UUID.fromString(selected):scoped==null?local.locationId():
                scoped.venueIds().size()==1?scoped.venueIds().iterator().next():null;
        } catch(IllegalArgumentException e) { throw new Problem(400,"INVALID_VENUE"); }
        check(venue!=null && (scoped!=null?scoped.canAccessVenue(venue):
            venue.equals(local.locationId()) || local.role().name().equals("TENANT_ADMIN")),403,"FORBIDDEN");
        bind(tenant);
        var role=one(h.db.queryForList("""
            select u.role from app_user u join location l on l.tenant_id=u.tenant_id
            where u.id=? and u.tenant_id=? and l.id=? and u.status='ACTIVE'
            and (u.location_id=l.id or u.role='TENANT_ADMIN')
            and u.role in ('STAFF','SUPERVISOR','VENUE_MANAGER','TENANT_ADMIN')
            """,String.class,id,tenant,venue));
        check(scoped!=null?scoped.roles().contains(role):role.equals(local.role().name()),403,"FORBIDDEN");
        return new User(new Scope(tenant,venue),id,role);
    }
    public Issued issue(Scope s,UUID stayId) {
        var issued=codes.issue();
        return new Issued(issued.plainCode(),issued.hash());
    }
    public void revokeByStay(Scope s,UUID stayId) {
        h.db.update("""
            update customer_session set state='REVOKED',end_reason='REVOKED',ended_at=?,updated_at=?,version=version+1
            where tenant_id=? and venue_id=? and stay_id=? and session_kind='STAY' and state='ACTIVE'
            """,h.now(),h.now(),s.tenant(),s.venue(),stayId);
    }
    private static String guestHash(UUID stayId,UUID id) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(("stay:"+stayId+":"+id).getBytes(StandardCharsets.UTF_8)));
        } catch(java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
    public Object createGuestSession(Scope s,UUID stayId,UUID room) {
        UUID id=UUID.randomUUID();
        Instant now=h.clock.instant();
        Instant checkout=h.db.queryForObject("select check_out_at from stay where tenant_id=? and venue_id=? and id=?",
            Timestamp.class,s.tenant(),s.venue(),stayId).toInstant();
        Instant end=Collections.min(List.of(checkout,now.plus(absolute)));
        Instant expiry=Collections.min(List.of(end,now.plus(idle)));
        h.db.update("""
            insert into customer_session(id,tenant_id,venue_id,resource_id,mobile_hash,state,session_kind,stay_id,
              activated_at,last_activity_at,expires_at) values(?,?,?,?,?,'ACTIVE','STAY',?,?,?,?)
            """,id,s.tenant(),s.venue(),room,guestHash(stayId,id),stayId,h.now(),h.now(),Timestamp.from(expiry));
        String token=Jwts.builder().claim("typ","stay_session").claim("sid",id.toString())
            .claim("tid",s.tenant().toString()).claim("rid",room.toString()).issuedAt(Date.from(now))
            .expiration(Date.from(end)).signWith(key,Jwts.SIG.HS256).compact();
        return new VerifyStayResponse(id,token,"STAY","ACTIVE",expiry,end);
    }
    public org.springframework.security.core.Authentication authenticateHotel(String token,boolean allowView) {
        User principal;
        try {
            try { principal=authenticate(token,false); }
            catch(io.jsonwebtoken.JwtException invalid) {
                if(!allowView) throw invalid;
                principal=authenticate(token,true);
            }
        } catch(io.jsonwebtoken.JwtException | IllegalArgumentException | Problem invalid) {
            throw new com.venuenexus.common.error.ApiException(com.venuenexus.common.error.ErrorCode.AUTH_TOKEN_INVALID);
        }
        return new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(principal,null,
            List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority(
                principal.guest()?"ROLE_CUSTOMER_SESSION":"ROLE_ORDER_VIEW")));
    }
    public User authenticate(String token,boolean readOnly) {
        var jwt=Jwts.parser().verifyWith(readOnly?view:key).require("typ",readOnly?"order_view":"stay_session")
            .build().parseSignedClaims(token);
        var claims=jwt.getPayload();
        check("HS256".equals(jwt.getHeader().getAlgorithm()) && claims.getExpiration()!=null,401,"INVALID_SESSION");
        var id=UUID.fromString(claims.get("sid",String.class));
        var tenant=UUID.fromString(claims.get("tid",String.class));
        if(readOnly) {
            check((id+":ov").equals(claims.getId()) && Boolean.FALSE.equals(
                redis.hasKey("nexus:s2:session:order-view:revoked:"+claims.getId())),401,"INVALID_SESSION");
        }
        return tx.execute(status->{
            bind(tenant);
            UUID venue;
            if(readOnly) {
                venue=one(h.db.queryForList("""
                    select venue_id from customer_session where id=? and tenant_id=? and session_kind='STAY'
                    and ended_at is not null and state<>'ACTIVE'
                    """,UUID.class,id,tenant));
            } else {
                Instant expiry=Collections.min(List.of(claims.getExpiration().toInstant(),h.clock.instant().plus(idle)));
                venue=one(h.db.queryForList("""
                    update customer_session c set last_activity_at=?,expires_at=?,updated_at=?
                    where c.id=? and c.tenant_id=? and c.resource_id=? and c.session_kind='STAY'
                    and c.state='ACTIVE' and c.ended_at is null and c.expires_at>?
                    and exists(select 1 from stay s where s.id=c.stay_id and s.tenant_id=c.tenant_id
                        and s.venue_id=c.venue_id and s.status='ACTIVE' and s.check_out_at>?) returning c.venue_id
                    """,UUID.class,h.now(),Timestamp.from(expiry),h.now(),id,tenant,
                    UUID.fromString(claims.get("rid",String.class)),h.now(),h.now()));
            }
            return new User(new Scope(tenant,venue),id,readOnly?"VIEW":"CUSTOMER");
        });
    }
    public void forEachVenue(java.util.function.Consumer<Scope> action) {
        for(UUID tenant:h.db.queryForList("select id from tenant order by id",UUID.class)) {
            var venues=tx.execute(st->{bind(tenant);return h.db.queryForList(
                "select id from location where tenant_id=? order by id",UUID.class,tenant);});
            for(UUID venue:venues) tx.executeWithoutResult(st->{bind(tenant);action.accept(new Scope(tenant,venue));});
        }
    }
    @org.springframework.scheduling.annotation.Scheduled(fixedDelay=60000)
    public void expireIdle() {
        forEachVenue(s->h.db.update("""
            update customer_session c set state='EXPIRED',end_reason='IDLE',ended_at=?,updated_at=?,version=version+1
            where tenant_id=? and venue_id=? and session_kind='STAY' and state='ACTIVE' and expires_at<=?
            and exists(select 1 from stay a where a.id=c.stay_id and a.check_out_at>?)
            """,h.now(),h.now(),s.tenant(),s.venue(),h.now(),h.now()));
    }
}
