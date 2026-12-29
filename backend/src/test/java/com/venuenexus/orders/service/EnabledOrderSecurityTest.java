package com.venuenexus.orders.service;

import com.venuenexus.port.CheckoutInvalidationPort;
import com.venuenexus.port.PaymentStatusQueryPort;
import com.venuenexus.security.StaffRole;
import com.venuenexus.security.context.CurrentStaff;
import com.venuenexus.security.denylist.TokenDenylist;
import com.venuenexus.security.jwt.*;
import com.venuenexus.venue.entity.Location;
import com.venuenexus.venue.repository.LocationRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.http.HttpMethod;

import java.time.Instant;
import java.util.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={
    "venue.orders.enabled=true","nexus.stock.enabled=true",
    "SESSION_CREDENTIAL_SIGNING_KEY=test-only-session-credential-not-for-production",
    "ORDER_VIEW_SIGNING_KEY=test-only-order-view-credential-not-for-production"
})
@AutoConfigureMockMvc
class EnabledOrderSecurityTest {
    @Autowired MockMvc mvc;
    @MockitoBean PaymentStatusQueryPort payments;
    @MockitoBean CheckoutInvalidationPort invalidation;
    @MockitoBean StaffJwtService tokens;
    @MockitoBean TokenDenylist denylist;
    @MockitoBean CurrentStaffTokenValidator validator;
    @MockitoBean LocationRepository locations;
    @MockitoBean JdbcOrderStore store;
    @MockitoBean com.venuenexus.session.repository.CustomerSessionRepository sessions;
    @MockitoBean org.springframework.data.redis.core.StringRedisTemplate redis;

    final UUID user = UUID.randomUUID(), tenant = UUID.randomUUID(), venue = UUID.randomUUID();
    final String id = UUID.randomUUID().toString();

    private void login(StaffRole role) {
        var claims = new StaffTokenClaims(user,"access",role,tenant,null,venue,null,"test","test","test",
                Instant.now(),Instant.now().plusSeconds(300));
        when(tokens.parseAndValidate("staff")).thenReturn(claims);
        when(locations.findByTenantIdAndId(tenant,venue)).thenReturn(Optional.of(new Location()));
    }

    @Test void allStaffRoutesDenyUnscopedPlatformAdmin() throws Exception {
        login(StaffRole.PLATFORM_ADMIN);
        for (String spec : List.of("GET orders","GET orders/"+id,"POST orders/"+id+"/accept",
                "POST orders/"+id+"/reject","POST orders/"+id+"/cancel","POST orders/"+id+"/served",
                "GET department-queue","POST tickets/"+id+"/status","POST tickets/"+id+"/reset",
                "GET users/"+id+"/departments","PUT users/"+id+"/departments","GET stock","PUT stock/"+id)) {
            String[] parts = spec.split(" ");
            String body = parts[1].endsWith("departments") ? "{\"departments\":[]}" :
                    parts[1].endsWith("status") ? "{\"status\":\"READY\"}" :
                    parts[1].startsWith("stock") ? "{\"quantity\":1}" : "{\"reason\":\"Test reason\"}";
            mvc.perform(request(HttpMethod.valueOf(parts[0]),"/api/v1/staff/"+parts[1])
                    .header("Authorization","Bearer staff").param("venueId",venue.toString())
                    .contentType("application/json").content(body)).andExpect(status().isForbidden());
        }
        verifyNoInteractions(store);
    }

    @Test void staffCanReadScopedOrdersButCannotManageStockOrRecover() throws Exception {
        login(StaffRole.STAFF);
        var scope = new Orders.Scope(tenant,venue);
        when(store.departments(scope,user)).thenReturn(Set.of("KITCHEN"));
        mvc.perform(get("/api/v1/staff/orders").header("Authorization","Bearer staff"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.orders").isArray());
        verify(store).list(scope,null,null);
        mvc.perform(get("/api/v1/staff/orders").param("venueId",UUID.randomUUID().toString())
                .header("Authorization","Bearer staff")).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/staff/stock").param("venueId",venue.toString())
                .header("Authorization","Bearer staff")).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/staff/tickets/"+id+"/reset").header("Authorization","Bearer staff")
                .contentType("application/json").content("{\"reason\":\"Test reason\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/staff/users/"+id+"/departments").header("Authorization","Bearer staff"))
                .andExpect(status().isForbidden());
        verify(store,never()).byTicket(any(),any());
        verify(store,never()).stock(any());
        org.junit.jupiter.api.Assertions.assertTrue(CurrentStaff.current().isEmpty());
    }

    @Test void signedCustomerReadsOnlyOwnSessionAndCannotUseAnotherOrdersId() throws Exception {
        var sid = UUID.randomUUID();
        var rid = UUID.randomUUID();
        var row = new com.venuenexus.session.entity.CustomerSession();
        row.setId(sid);
        row.setResourceId(rid);
        row.setTenantId(tenant);
        row.setVenueId(venue);
        row.setState(com.venuenexus.session.entity.SessionState.ACTIVE);
        row.setExpiresAt(java.time.OffsetDateTime.now().plusMinutes(10));
        when(sessions.findByTenantIdAndId(tenant,sid)).thenReturn(Optional.of(row));
        when(redis.hasKey("nexus:s2:session:revoked:"+sid)).thenReturn(false);
        var key = new javax.crypto.spec.SecretKeySpec(
                "test-only-session-credential-not-for-production".getBytes(java.nio.charset.StandardCharsets.UTF_8),
                "HmacSHA256");
        var token = io.jsonwebtoken.Jwts.builder().claim("typ","session").claim("sid",sid.toString())
                .claim("tid",tenant.toString()).claim("rid",rid.toString())
                .expiration(Date.from(Instant.now().plusSeconds(60)))
                .signWith(key,io.jsonwebtoken.Jwts.SIG.HS256).compact();
        String path="/api/v1/customer/orders";
        var scope = new Orders.Scope(tenant,venue);
        mvc.perform(get(path).servletPath(path).header("Authorization","Bearer "+token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.orders").isArray());
        verify(store).list(scope,sid,null);
        when(store.sessionForOrder(scope,UUID.fromString(id))).thenReturn(Optional.of(UUID.randomUUID()));
        String cancel = path+"/"+id+"/cancel";
        mvc.perform(post(cancel).servletPath(cancel).header("Authorization","Bearer "+token))
                .andExpect(status().isNotFound());
        verifyNoInteractions(invalidation);
    }

    @Test void customerRoutesRejectUuidOnlyCredentials() throws Exception {
        for (var req : List.of(get("/api/v1/customer/orders"),get("/api/v1/customer/orders/"+id),
                post("/api/v1/customer/orders"),post("/api/v1/customer/orders/"+id+"/cancel"))) {
            mvc.perform(req.header("X-Session-Id",id)).andExpect(status().isUnauthorized());
        }
        verifyNoInteractions(store);
    }
}
