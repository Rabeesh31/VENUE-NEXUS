package com.venuenexus.session.service;

import com.venuenexus.common.GlobalExceptionHandler;
import com.venuenexus.common.TraceIdFilter;
import com.venuenexus.port.ResourcePort;
import com.venuenexus.security.SecurityConfig;
import com.venuenexus.session.api.EndReason;
import com.venuenexus.session.api.SessionState;
import com.venuenexus.session.api.SessionView;
import com.venuenexus.session.config.SessionProperties;
import com.venuenexus.session.controller.CustomerSessionController;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {
        CustomerSessionController.class,
        SessionActivityFilterAndCustomerEndpointTest.ProbeCustomerController.class
})
@ActiveProfiles("test")
@Import({
        SecurityConfig.class,
        SessionCredentialService.class,
        CustomerSessionController.class,
        SessionActivityFilterAndCustomerEndpointTest.ProbeCustomerController.class,
        TraceIdFilter.class,
        GlobalExceptionHandler.class,
        SessionActivityFilterAndCustomerEndpointTest.TestBeans.class
})
class SessionActivityFilterAndCustomerEndpointTest {

    private static final Instant NOW = Instant.parse("2026-12-08T10:00:00Z");
    private static final UUID TENANT_A = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID VENUE_A1 = UUID.fromString("aaaa1111-1111-1111-1111-111111111111");
    private static final UUID RESOURCE_1 = UUID.fromString("cccc1111-1111-1111-1111-111111111111");

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private SessionCredentialService credentialService;

    @MockBean
    private RedisSessionRevocationService revocationService;
    @MockBean
    private SessionServiceImpl sessionService;
    @MockBean
    private ResourcePort resourcePort;

    @AfterEach
    void verifySessionContextCleared() {
        assertThat(CustomerSessionContext.get()).isEmpty();
    }

    @Test
    void activeSessionReturnsStatusAndThrottlesActivityUpdates() throws Exception {
        UUID sid = UUID.randomUUID();
        Instant expiresAt = NOW.plusSeconds(6 * 3600L);
        String token = credentialService.issue(sid, TENANT_A, RESOURCE_1, expiresAt);

        when(revocationService.isRevoked(sid)).thenReturn(false);
        when(sessionService.findSession(TENANT_A, sid)).thenReturn(Optional.of(
                new SessionView(sid, TENANT_A, VENUE_A1, RESOURCE_1, "+91 ****** 3210",
                        SessionState.ACTIVE, null, UUID.randomUUID(),
                        NOW.minusSeconds(60), NOW.minusSeconds(40), NOW.minusSeconds(40), expiresAt, null)
        ));
        when(resourcePort.find(TENANT_A, RESOURCE_1)).thenReturn(Optional.of(
                new ResourcePort.ResourceInfo(RESOURCE_1, TENANT_A, VENUE_A1, "Table 7", ResourcePort.ResourceStatus.AVAILABLE)
        ));
        when(revocationService.tryAcquireActivityTouch(sid)).thenReturn(true, false);

        mockMvc.perform(get("/api/v1/customer/session")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("ACTIVE"))
                .andExpect(jsonPath("$.resource").value("Table 7"))
                .andExpect(jsonPath("$.idleExpiresInSeconds").value(900))
                .andExpect(jsonPath("$.endReason").doesNotExist());

        mockMvc.perform(get("/api/v1/customer/session")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        verify(sessionService).touchActivity(TENANT_A, sid, NOW);
    }

    @Test
    void tSes04_idleLongerThan15MinutesClosesWithIdleAndReturnsSessionExpired401() throws Exception {
        UUID sid = UUID.randomUUID();
        Instant expiresAt = NOW.plusSeconds(6 * 3600L);
        String token = credentialService.issue(sid, TENANT_A, RESOURCE_1, expiresAt);

        when(revocationService.isRevoked(sid)).thenReturn(false);
        when(sessionService.findSession(TENANT_A, sid)).thenReturn(Optional.of(
                new SessionView(sid, TENANT_A, VENUE_A1, RESOURCE_1, "+91 ****** 3210",
                        SessionState.ACTIVE, null, UUID.randomUUID(),
                        NOW.minusSeconds(3600), NOW.minusSeconds(3500), NOW.minusSeconds(16 * 60L), expiresAt, null)
        ));

        mockMvc.perform(get("/api/v1/customer/session")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("SESSION_EXPIRED"));

        verify(sessionService).expireIdle(TENANT_A, sid);
    }

    @Test
    void assumptionA5_pendingAndClosedAllowedOnlyOnStatusAndEndEndpoints() throws Exception {
        UUID pendingId = UUID.randomUUID();
        Instant expiresAt = NOW.plusSeconds(6 * 3600L);
        String pendingToken = credentialService.issue(pendingId, TENANT_A, RESOURCE_1, expiresAt);

        when(revocationService.isRevoked(pendingId)).thenReturn(false);
        when(sessionService.findSession(TENANT_A, pendingId)).thenReturn(Optional.of(
                new SessionView(pendingId, TENANT_A, VENUE_A1, RESOURCE_1, "+91 ****** 3210",
                        SessionState.PENDING_STAFF_CONFIRMATION, null, null,
                        NOW.minusSeconds(30), null, NOW.minusSeconds(30), expiresAt, null)
        ));
        when(resourcePort.find(TENANT_A, RESOURCE_1)).thenReturn(Optional.of(
                new ResourcePort.ResourceInfo(RESOURCE_1, TENANT_A, VENUE_A1, "Table 7", ResourcePort.ResourceStatus.AVAILABLE)
        ));
        when(sessionService.endManual(TENANT_A, pendingId)).thenReturn(
                new SessionView(pendingId, TENANT_A, VENUE_A1, RESOURCE_1, "+91 ****** 3210",
                        SessionState.CLOSED, EndReason.MANUAL, null,
                        NOW.minusSeconds(30), null, NOW.minusSeconds(30), expiresAt, NOW)
        );

        mockMvc.perform(get("/api/v1/customer/session")
                        .header("Authorization", "Bearer " + pendingToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("PENDING_STAFF_CONFIRMATION"))
                .andExpect(jsonPath("$.resource").value("Table 7"));

        mockMvc.perform(post("/api/v1/customer/session/end")
                        .header("Authorization", "Bearer " + pendingToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("CLOSED"))
                .andExpect(jsonPath("$.endReason").value("MANUAL"));

        mockMvc.perform(get("/api/v1/customer/orders-probe")
                        .header("Authorization", "Bearer " + pendingToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SESSION_NOT_ACTIVE"));

        UUID closedId = UUID.randomUUID();
        String closedToken = credentialService.issue(closedId, TENANT_A, RESOURCE_1, expiresAt);
        when(revocationService.isRevoked(closedId)).thenReturn(true);
        when(sessionService.findSession(TENANT_A, closedId)).thenReturn(Optional.of(
                new SessionView(closedId, TENANT_A, VENUE_A1, RESOURCE_1, "+91 ****** 3210",
                        SessionState.CLOSED, EndReason.REVOKED, null,
                        NOW.minusSeconds(120), null, NOW.minusSeconds(120), expiresAt, NOW.minusSeconds(10))
        ));

        mockMvc.perform(get("/api/v1/customer/session")
                        .header("Authorization", "Bearer " + closedToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("CLOSED"))
                .andExpect(jsonPath("$.endReason").value("REVOKED"))
                .andExpect(jsonPath("$.resource").doesNotExist())
                .andExpect(jsonPath("$.idleExpiresInSeconds").doesNotExist());

        mockMvc.perform(get("/api/v1/customer/orders-probe")
                        .header("Authorization", "Bearer " + closedToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("SESSION_EXPIRED"));
    }

    @Test
    void missingTamperedOrExpiredCredentialsReturnSessionExpired401() throws Exception {
        UUID sid = UUID.randomUUID();
        String expired = credentialService.issue(sid, TENANT_A, RESOURCE_1, NOW.minusSeconds(5));
        String valid = credentialService.issue(sid, TENANT_A, RESOURCE_1, NOW.plusSeconds(300));
        String tampered = valid.substring(0, valid.length() - 2) + "AA";

        mockMvc.perform(get("/api/v1/customer/session"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("SESSION_EXPIRED"));

        mockMvc.perform(get("/api/v1/customer/session").header("Authorization", "Bearer " + expired))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("SESSION_EXPIRED"));

        mockMvc.perform(get("/api/v1/customer/session").header("Authorization", "Bearer " + tampered))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("SESSION_EXPIRED"));

        verify(sessionService, never()).findSession(any(), any());
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @EnableConfigurationProperties(SessionProperties.class)
    static class TestBootApp {
    }

    @TestConfiguration
    static class TestBeans {
        @Bean
        Clock testClock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }

        @Bean
        JwtDecoder jwtDecoder() {
            return mock(JwtDecoder.class);
        }
    }

    @RestController
    static class ProbeCustomerController {
        @GetMapping("/api/v1/customer/orders-probe")
        Map<String, String> probeOrders() {
            return Map.of("ok", "true");
        }
    }
}
