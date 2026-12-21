package com.venuenexus.notifications;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.venuenexus.notifications.service.NotificationProjection;
import com.venuenexus.ops.service.OpsLiveService;
import com.venuenexus.port.LocationDirectoryPort;
import com.venuenexus.port.OpsDataQueryPort;
import com.venuenexus.port.ResourcePort;
import com.venuenexus.session.api.SessionState;
import com.venuenexus.session.domain.CustomerSession;
import com.venuenexus.session.repository.CustomerSessionRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Tests Task 06: T-OPS-02, T-OPS-03, T-OPS-05 (notification deduplication, role audience hierarchy,
 * venue-timezone live ops figures, Needs Attention list, and tenant/venue isolation).
 */
@SpringBootTest(classes = {
        com.venuenexus.VenueNexusPhase3Application.class,
        NotificationsAndOpsTest.TestSecurityConfig.class
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class NotificationsAndOpsTest {

    private static final String ISSUER = "http://localhost:8081/realms/venue-nexus";
    private static final UUID TENANT_A = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID TENANT_B = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID VENUE_A1 = UUID.fromString("aaaa1111-1111-1111-1111-111111111111");
    private static final UUID VENUE_A2 = UUID.fromString("aaaa2222-2222-2222-2222-222222222222");
    private static final UUID VENUE_B1 = UUID.fromString("bbbb1111-1111-1111-1111-111111111111");
    private static final UUID RESOURCE_1 = UUID.fromString("cccc1111-1111-1111-1111-111111111111");
    private static final KeyPair KEY_PAIR = generateRsaKeyPair();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private NotificationProjection projection;

    @Autowired
    private CustomerSessionRepository sessionRepository;

    @MockBean
    private ResourcePort resourcePort;

    @MockBean
    private LocationDirectoryPort locationDirectoryPort;

    @MockBean
    private OpsDataQueryPort opsDataQueryPort;

    @Test
    void tOps03_tOps05_notificationProjectionIsIdempotentAndRespectsRoleHierarchyAndReadState() throws Exception {
        var locA1 = new LocationDirectoryPort.LocationInfo(VENUE_A1, TENANT_A, "A1", "Asia/Kolkata");
        when(locationDirectoryPort.findByTenantAndId(TENANT_A, VENUE_A1)).thenReturn(Optional.of(locA1));
        when(locationDirectoryPort.findByTenantAndId(TENANT_A, VENUE_B1)).thenReturn(Optional.empty());
        when(resourcePort.find(TENANT_A, RESOURCE_1)).thenReturn(Optional.of(
                new ResourcePort.ResourceInfo(RESOURCE_1, TENANT_A, VENUE_A1, "Table 7", ResourcePort.ResourceStatus.AVAILABLE)
        ));

        String evt1 = "evt-order-" + UUID.randomUUID();
        NotificationProjection.NotificationEvent orderEvent = new NotificationProjection.NotificationEvent(
                evt1, "order.placed", TENANT_A, VENUE_A1, UUID.randomUUID(), RESOURCE_1,
                null, "A-0042", null, false, Instant.now()
        );
        // Delivered twice -> only one row inserted
        assertThat(projection.project(orderEvent)).isTrue();
        assertThat(projection.project(orderEvent)).isFalse();

        // T-OPS-05: payment.needs_review -> NEEDS_REVIEW (ROLE:SUPERVISOR)
        String evtReview = "evt-rev-" + UUID.randomUUID();
        assertThat(projection.project(new NotificationProjection.NotificationEvent(
                evtReview, "payment.needs_review", TENANT_A, VENUE_A1, UUID.randomUUID(), RESOURCE_1,
                null, null, null, true, Instant.now()
        ))).isTrue();

        // refund.requested -> REFUND_PENDING (ROLE:VENUE_MANAGER)
        String evtRefund = "evt-rfd-" + UUID.randomUUID();
        assertThat(projection.project(new NotificationProjection.NotificationEvent(
                evtRefund, "refund.requested", TENANT_A, VENUE_A1, UUID.randomUUID(), RESOURCE_1,
                null, null, null, false, Instant.now()
        ))).isTrue();

        String waiterToken = signJwt(TENANT_A.toString(), List.of(VENUE_A1.toString()), List.of("STAFF"));
        String supervisorToken = signJwt(TENANT_A.toString(), List.of(VENUE_A1.toString()), List.of("SUPERVISOR"));
        String managerToken = signJwt(TENANT_A.toString(), List.of(VENUE_A1.toString()), List.of("VENUE_MANAGER"));

        // STAFF sees only NEW_ORDER (STAFF_ALL), not NEEDS_REVIEW or REFUND_PENDING
        mockMvc.perform(get("/api/v1/staff/notifications?venueId=" + VENUE_A1)
                        .header("Authorization", "Bearer " + waiterToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].kind").value("NEW_ORDER"))
                .andExpect(jsonPath("$.unreadCount").value(1));

        // SUPERVISOR sees NEW_ORDER + NEEDS_REVIEW (2 items), not REFUND_PENDING
        mockMvc.perform(get("/api/v1/staff/notifications?venueId=" + VENUE_A1)
                        .header("Authorization", "Bearer " + supervisorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.unreadCount").value(2));

        // VENUE_MANAGER sees higher + lower audiences (3 items)
        var mgrResp = mockMvc.perform(get("/api/v1/staff/notifications?venueId=" + VENUE_A1)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.unreadCount").value(3))
                .andReturn();

        String firstId = new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(mgrResp.getResponse().getContentAsString())
                .path("items").get(0).path("notificationId").asText();

        mockMvc.perform(post("/api/v1/staff/notifications/{id}/read", firstId)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.read").value(true));

        mockMvc.perform(get("/api/v1/staff/notifications?venueId=" + VENUE_A1)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(2));
    }

    @Test
    void tOps02_tOps05_liveDashboardAndAttentionRespectVenueTimezoneAndIsolation() throws Exception {
        UUID isolatedVenue = UUID.fromString("aaaa3333-3333-3333-3333-333333333333");
        var loc = new LocationDirectoryPort.LocationInfo(isolatedVenue, TENANT_A, "A3", null);
        when(locationDirectoryPort.findByTenantAndId(TENANT_A, isolatedVenue)).thenReturn(Optional.of(loc));
        when(locationDirectoryPort.findByTenantAndId(TENANT_A, VENUE_B1)).thenReturn(Optional.empty());
        when(locationDirectoryPort.findByTenantAndId(TENANT_A, VENUE_A2)).thenReturn(Optional.of(
                new LocationDirectoryPort.LocationInfo(VENUE_A2, TENANT_A, "A2", "Asia/Kolkata")));

        CustomerSession active = CustomerSession.newPending(
                UUID.randomUUID(), TENANT_A, isolatedVenue, RESOURCE_1,
                "d".repeat(64), "+91 ****** 9001", Instant.now().minusSeconds(60), Instant.now().plusSeconds(3600)
        );
        active.applyTransition(SessionState.PENDING_STAFF_CONFIRMATION, null, null, Instant.now().minusSeconds(60));
        active.applyTransition(SessionState.ACTIVE, null, UUID.randomUUID(), Instant.now().minusSeconds(30));
        sessionRepository.saveAndFlush(active);

        CustomerSession otherVenuePending = CustomerSession.newPending(
                UUID.randomUUID(), TENANT_A, VENUE_A2, RESOURCE_1,
                "e".repeat(64), "+91 ****** 9002", Instant.now().minusSeconds(60), Instant.now().plusSeconds(3600)
        );
        otherVenuePending.applyTransition(SessionState.PENDING_STAFF_CONFIRMATION, null, null, Instant.now().minusSeconds(60));
        sessionRepository.saveAndFlush(otherVenuePending);

        when(opsDataQueryPort.fetchLiveMetrics(eq(TENANT_A), eq(isolatedVenue), any(), any(), anyInt()))
                .thenReturn(new OpsDataQueryPort.LiveVenueMetrics(
                        Map.of("PLACED", 2L, "READY", 1L), 1L, 48000L, 125000L, 1L, 2L, 3L
                ));
        when(opsDataQueryPort.fetchAttentionItems(eq(TENANT_A), eq(isolatedVenue), any()))
                .thenReturn(List.of(new OpsDataQueryPort.AttentionItem(
                        "RECONCILE_MISMATCH", UUID.randomUUID(), "Amount differs at provider",
                        Instant.now(), List.of("REVERIFY_PAYMENT")
                )));

        String supervisorToken = signJwt(TENANT_A.toString(), List.of(isolatedVenue.toString()), List.of("SUPERVISOR"));

        mockMvc.perform(get("/api/v1/staff/ops/live?venueId=" + isolatedVenue)
                        .header("Authorization", "Bearer " + supervisorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.venueId").value(isolatedVenue.toString()))
                .andExpect(jsonPath("$.timezone").value("Asia/Kolkata"))
                .andExpect(jsonPath("$.activeSessions").value(1))
                .andExpect(jsonPath("$.pendingConfirmations").value(0))
                .andExpect(jsonPath("$.paidTodayPaise").value(125000))
                .andExpect(jsonPath("$.paymentsNeedingReview").value(3));

        mockMvc.perform(get("/api/v1/staff/ops/attention?venueId=" + isolatedVenue)
                        .header("Authorization", "Bearer " + supervisorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].category").value("RECONCILE_MISMATCH"))
                .andExpect(jsonPath("$.items[0].allowedActions[0]").value("REVERIFY_PAYMENT"));

        // Other venue of same tenant -> 403; other tenant -> 404
        mockMvc.perform(get("/api/v1/staff/ops/live?venueId=" + VENUE_A2)
                        .header("Authorization", "Bearer " + supervisorToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/staff/ops/live?venueId=" + VENUE_B1)
                        .header("Authorization", "Bearer " + supervisorToken))
                .andExpect(status().isNotFound());
    }

    private static KeyPair generateRsaKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static String signJwt(String tenantId, List<String> venueIds, List<String> roles) throws Exception {
        JWTClaimsSet.Builder claims = new JWTClaimsSet.Builder()
                .issuer(ISSUER)
                .subject(UUID.randomUUID().toString())
                .issueTime(Date.from(Instant.now().minusSeconds(10)))
                .expirationTime(Date.from(Instant.now().plusSeconds(300)))
                .claim("roles", roles);
        if (tenantId != null) {
            claims.claim("tenant_id", tenantId);
        }
        if (venueIds != null) {
            claims.claim("venue_ids", venueIds);
        }
        SignedJWT signedJwt = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims.build());
        signedJwt.sign(new RSASSASigner((RSAPrivateKey) KEY_PAIR.getPrivate()));
        return signedJwt.serialize();
    }

    @TestConfiguration
    static class TestSecurityConfig {
        @Bean
        @Primary
        JwtDecoder jwtDecoder() {
            NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey((RSAPublicKey) KEY_PAIR.getPublic()).build();
            decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(ISSUER));
            return decoder;
        }
    }
}
