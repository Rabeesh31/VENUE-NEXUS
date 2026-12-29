package com.venuenexus.orders.service;

import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.port.PaymentStatusQueryPort;
import com.venuenexus.security.ScopeContext;
import com.venuenexus.security.StaffRole;
import com.venuenexus.security.context.CurrentStaff;
import com.venuenexus.session.api.SessionState;
import com.venuenexus.session.entity.CustomerSession;
import com.venuenexus.session.repository.CustomerSessionRepository;
import com.venuenexus.session.service.CustomerSessionContext;
import com.venuenexus.session.service.PaymentInFlightGuard;
import com.venuenexus.venue.entity.Location;
import com.venuenexus.venue.repository.LocationRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Instant;
import java.util.*;

import static com.venuenexus.orders.service.Orders.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class Phase3BridgeTest {
    final OrderWorkflowTest f = new OrderWorkflowTest();
    final UUID tenant = f.scope.tenantId(), venue = f.scope.venueId(), user = f.staff.id();
    final CustomerSessionRepository sessions = mock(CustomerSessionRepository.class);
    final LocationRepository locations = mock(LocationRepository.class);
    final PaymentStatusQueryPort payments = mock(PaymentStatusQueryPort.class);
    final PaymentInFlightGuard guard = new PaymentInFlightGuard(payments, sessions);
    final SessionOrderAccess access = new SessionOrderAccess(f.store, sessions, locations, () -> null);

    @AfterEach void clear() {
        CustomerSessionContext.clear();
        CurrentStaff.clear();
        ScopeContext.clear();
        SecurityContextHolder.clearContext();
    }

    void authenticate(Object id, String... authorities) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                id, null, AuthorityUtils.createAuthorityList(authorities)));
    }

    void staff(String role, String... authorities) {
        ScopeContext.set(new ScopeContext.ScopePrincipal(user, tenant, Set.of(venue), Set.of(role)));
        when(locations.findByTenantIdAndId(tenant, venue)).thenReturn(Optional.of(new Location()));
        authenticate(user.toString(), authorities);
    }

    @Test void scopedStaffUsesAssignmentsAndCannotEscalate() {
        f.store.assigned = Set.of("KITCHEN");
        staff("STAFF", "TICKET_WORK", "OPS_RECOVER", "STOCK_MANAGE");
        var caller = access.current();
        assertEquals(Set.of(Permission.TICKET_WORK), caller.permissions());
        f.service.accept(f.staff, f.id);
        assertEquals(1, f.service.queue(caller).tickets().get(Stage.NEW).size());
        assertThrows(Failure.class, () -> f.service.get(caller, f.id));
    }

    @Test void supervisorCanRecoverAcrossDepartmentsButNotManageStock() {
        staff("SUPERVISOR", "TICKET_WORK", "OPS_RECOVER", "STOCK_MANAGE");
        var caller = access.current();
        assertTrue(caller.allDepartments());
        assertTrue(caller.permissions().contains(Permission.OPS_RECOVER));
        assertFalse(caller.permissions().contains(Permission.STOCK_MANAGE));
    }

    @Test void localStaffTokenStillUsesVerifiedLocation() {
        CurrentStaff.set(new CurrentStaff(user, StaffRole.VENUE_MANAGER, tenant, null, venue, null, "test"));
        authenticate(user, "ROLE_VENUE_MANAGER");
        when(locations.findByTenantIdAndId(tenant, venue)).thenReturn(Optional.of(new Location()));
        assertTrue(access.current().permissions().contains(Permission.STAFF_USER_MANAGE));
        assertThrows(Failure.class, () -> new SessionOrderAccess(f.store, sessions, locations,
                () -> UUID.randomUUID().toString()).current());
    }

    @Test void wrongTenantLocationAndPlatformAreDenied() {
        staff("TENANT_ADMIN", "ORDER_MANAGE");
        when(locations.findByTenantIdAndId(tenant, venue)).thenReturn(Optional.empty());
        assertThrows(Failure.class, access::current);
        staff("PLATFORM_ADMIN", "ORDER_MANAGE");
        assertThrows(Failure.class, access::current);
    }

    @Test void orderViewIsBoundToSubjectAndExpiry() {
        authenticate(f.session.toString(), "ROLE_ORDER_VIEW", "ROLE_CUSTOMER_SESSION");
        view(Instant.now().plusSeconds(300));
        var caller = access.current();
        assertTrue(caller.readOnly());
        assertEquals(f.id, f.service.get(caller, f.id).orderId());
        assertThrows(Failure.class, () -> f.service.cancel(caller, f.id, null));
        view(Instant.now().minusSeconds(1));
        assertThrows(Failure.class, access::current);
        view(Instant.now().plusSeconds(300));
        authenticate(UUID.randomUUID().toString(), "ROLE_ORDER_VIEW");
        assertThrows(Failure.class, access::current);
    }

    void view(Instant expires) {
        CustomerSessionContext.set(new CustomerSessionContext.CustomerSessionPrincipal(f.session, tenant,
                venue, UUID.randomUUID(), SessionState.CLOSED, Instant.now(), expires, null, Instant.now(), true));
    }

    CustomerSession session() {
        var session = new CustomerSession();
        session.setTenantId(tenant);
        session.setVenueId(venue);
        session.setState(com.venuenexus.session.entity.SessionState.ACTIVE);
        when(sessions.lockByTenantIdAndId(tenant, f.session)).thenReturn(Optional.of(session));
        return session;
    }

    OrderWorkflowService workflow() {
        return new OrderConfiguration().orderWorkflowService(f.store, guard, f.registry, true, 15);
    }

    @Test void processingBlocksBothCancellationsUnderSessionLock() {
        session();
        when(payments.hasProcessingPayment(f.session)).thenReturn(true);
        var workflow = workflow();
        for (var actor : List.of(f.customer, f.staff)) {
            var error = assertThrows(ApiException.class, () -> workflow.cancel(actor, f.id, "Table issue"));
            assertEquals(ErrorCode.PAYMENT_IN_FLIGHT, error.getErrorCode());
        }
        var calls = inOrder(sessions, payments);
        calls.verify(sessions).lockByTenantIdAndId(tenant, f.session);
        calls.verify(payments).hasProcessingPayment(f.session);
        assertTrue(f.store.events.isEmpty());
    }

    @Test void inactiveSessionBlocksCustomerAndPlacementButAllowsStaffRecovery() {
        session().setState(com.venuenexus.session.entity.SessionState.ENDED_MANUAL);
        var workflow = workflow();
        assertEquals(ErrorCode.SESSION_NOT_ACTIVE,
                assertThrows(ApiException.class, () -> guard.guardNewOrder(tenant, f.session)).getErrorCode());
        assertThrows(ApiException.class, () -> workflow.cancel(f.customer, f.id, null));
        assertEquals(Status.CANCELLED, workflow.cancel(f.staff, f.id, "Table issue").status());
    }

    @Test void activeBearerBindsResourceAndRejectsRevocation() throws Exception {
        var row = session();
        row.setId(f.session);
        row.setResourceId(UUID.randomUUID());
        row.setExpiresAt(java.time.OffsetDateTime.now().plusMinutes(10));
        when(sessions.findByTenantIdAndId(tenant,f.session)).thenReturn(Optional.of(row));
        var redis = mock(org.springframework.data.redis.core.StringRedisTemplate.class);
        when(redis.hasKey("nexus:s2:session:revoked:"+f.session)).thenReturn(false,true);
        String key=UUID.randomUUID().toString();
        var verifier = new com.venuenexus.session.service.OrderViewVerifierAdapter(sessions,redis,
                UUID.randomUUID().toString(),key);
        String token = io.jsonwebtoken.Jwts.builder().claim("typ","session").claim("sid",f.session.toString())
                .claim("tid",tenant.toString()).claim("rid",row.getResourceId().toString())
                .expiration(Date.from(Instant.now().plusSeconds(60)))
                .signWith(new javax.crypto.spec.SecretKeySpec(key.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                        "HmacSHA256"),io.jsonwebtoken.Jwts.SIG.HS256).compact();
        var entry = mock(com.venuenexus.security.handler.JsonAuthenticationEntryPoint.class);
        var filter = new com.venuenexus.security.filter.CustomerSessionAuthenticationFilter(null,entry,verifier);
        var req = new org.springframework.mock.web.MockHttpServletRequest("POST","/api/v1/customer/orders");
        var res = new org.springframework.mock.web.MockHttpServletResponse();
        req.addHeader("Authorization","Bearer "+token);
        filter.doFilter(req,res,(a,b)->assertEquals(f.customer,access.current()));
        verifyNoInteractions(entry);
        assertTrue(CustomerSessionContext.get().isEmpty());
        filter.doFilter(req,res,(a,b)->fail("revoked token"));
        verify(entry).commence(any(),any(),any());
    }

    @Test void signedOrderViewReachesTrackingOnlyAndFailsClosedOnRedisOutage() throws Exception {
        var redis = mock(org.springframework.data.redis.core.StringRedisTemplate.class);
        var secret = UUID.randomUUID().toString();
        var key = new javax.crypto.spec.SecretKeySpec(secret.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                "HmacSHA256");
        var verifier = new com.venuenexus.session.service.OrderViewVerifierAdapter(sessions, redis, secret,
                UUID.randomUUID().toString());
        var row = session();
        row.setId(f.session);
        row.setState(com.venuenexus.session.entity.SessionState.ENDED_PAID);
        row.setEndedAt(java.time.OffsetDateTime.now());
        when(sessions.findByTenantIdAndId(tenant, f.session)).thenReturn(Optional.of(row));
        String token = io.jsonwebtoken.Jwts.builder().id(f.session + ":ov").claim("typ", "order_view")
                .claim("sid", f.session.toString()).claim("tid", tenant.toString())
                .expiration(Date.from(Instant.now().plusSeconds(120)))
                .signWith(key, io.jsonwebtoken.Jwts.SIG.HS256).compact();
        var entry = mock(com.venuenexus.security.handler.JsonAuthenticationEntryPoint.class);
        var filter = new com.venuenexus.security.filter.CustomerSessionAuthenticationFilter(null, entry, verifier);
        var request = new org.springframework.mock.web.MockHttpServletRequest("GET", "/api/v1/customer/orders");
        request.addHeader("Authorization", "Bearer " + token);
        var response = new org.springframework.mock.web.MockHttpServletResponse();
        String redisKey = "nexus:s2:session:order-view:revoked:" + f.session + ":ov";
        when(redis.hasKey(redisKey)).thenReturn(false, true).thenThrow(new IllegalStateException("offline"));
        var reached = new java.util.concurrent.atomic.AtomicBoolean();
        filter.doFilter(request, response, (req, res) -> {
            var caller = access.current();
            assertTrue(caller.readOnly());
            assertEquals(f.id, f.service.get(caller, f.id).orderId());
            reached.set(true);
        });
        assertTrue(reached.get());
        assertTrue(CustomerSessionContext.get().isEmpty());
        assertNull(SecurityContextHolder.getContext().getAuthentication());
        request.setMethod("POST");
        filter.doFilter(request, response, (req, res) -> fail("POST reached controller"));
        verify(entry).commence(any(), any(), any());
        assertThrows(ApiException.class, () -> verifier.verifyAndBind(token));
        assertThrows(ApiException.class, () -> verifier.verifyAndBind(token));
        assertThrows(ApiException.class, () -> verifier.verifyAndBind("malformed"));
        verify(redis, times(3)).hasKey(redisKey);
        assertTrue(CustomerSessionContext.get().isEmpty());
    }

    @Test void liveViewUsesSameLateThresholdAndKeepsPaymentTotals() {
        var metrics = new OrderOpsMetrics(f.store);
        var financial = new com.venuenexus.port.OpsDataQueryPort.LiveVenueMetrics(Map.of(), 0, 100, 200, 3, 4, 5);
        f.service.accept(f.staff, f.id);
        var result = metrics.withOrders(f.scope, f.now.plusSeconds(901), 15, financial);
        assertEquals(2, result.lateTickets());
        assertEquals(Map.of("ACCEPTED", 1L), result.ordersByStatus());
        assertEquals(200, result.paidTodayPaise());
        assertEquals(100, result.unpaidTotalPaise());
        assertTrue(metrics.withOrders(new Scope(tenant, UUID.randomUUID()), f.now, 15, financial)
                .ordersByStatus().isEmpty());
    }

    @Test void closureCallbackIsSessionScopedAndReplaySafe() {
        f.ready();
        f.service.served(f.staff, f.id);
        f.store.payment(PaymentStatus.UNPAID, true);
        var row = session();
        row.setState(com.venuenexus.session.entity.SessionState.ENDED_MANUAL);
        when(sessions.findByTenantIdAndId(tenant, f.session)).thenReturn(Optional.of(row));
        UUID other = UUID.randomUUID();
        when(sessions.findByTenantIdAndId(tenant, other)).thenReturn(Optional.of(row));
        var callback = new OrderCompletionService(sessions, f.store, workflow());
        callback.completeServedOrders(tenant, other);
        assertEquals(Status.SERVED, f.store.order.status());
        callback.completeServedOrders(tenant, f.session);
        callback.completeServedOrders(tenant, f.session);
        assertEquals(Status.COMPLETED, f.store.order.status());
        assertEquals(5, f.events("order.status_changed"));
    }
}
