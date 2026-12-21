package com.venuenexus.settings;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.venuenexus.common.ApiException;
import com.venuenexus.common.ErrorCode;
import com.venuenexus.port.AuditPort;
import com.venuenexus.port.LocationDirectoryPort;
import com.venuenexus.port.OutboxPort;
import com.venuenexus.port.PaymentStatusQueryPort;
import com.venuenexus.session.api.EndReason;
import com.venuenexus.session.api.SessionState;
import com.venuenexus.session.api.SessionView;
import com.venuenexus.session.api.StaffActor;
import com.venuenexus.session.domain.CustomerSession;
import com.venuenexus.session.repository.CustomerSessionRepository;
import com.venuenexus.session.service.SessionServiceImpl;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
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
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Tests Task 05: T-AI-05, T-OPS-04, location settings validation/defaults/audit, 403 & cross-tenant 404.
 */
@SpringBootTest(classes = {
        com.venuenexus.VenueNexusPhase3Application.class,
        FlagsSettingsAndRecoveryTest.TestSecurityConfig.class
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class FlagsSettingsAndRecoveryTest {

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
    private CustomerSessionRepository sessionRepository;

    @Autowired
    private SessionServiceImpl sessionService;

    @MockBean
    private LocationDirectoryPort locationDirectoryPort;

    @MockBean
    private PaymentStatusQueryPort paymentStatusQueryPort;

    @MockBean
    private AuditPort auditPort;

    @MockBean
    private OutboxPort outboxPort;

    @Test
    void tAi05_aiFlagsDefaultOffAuditedAndEnforceAiAdminAndCrossTenant404() throws Exception {
        var locA1 = new LocationDirectoryPort.LocationInfo(VENUE_A1, TENANT_A, "A1", "Asia/Kolkata");
        when(locationDirectoryPort.findByTenantAndId(TENANT_A, VENUE_A1)).thenReturn(Optional.of(locA1));
        when(locationDirectoryPort.findByTenantAndId(TENANT_A, VENUE_B1)).thenReturn(Optional.empty());
        when(locationDirectoryPort.listByTenant(TENANT_A)).thenReturn(List.of(locA1));

        String tenantAdminToken = signJwt(TENANT_A.toString(), List.of(VENUE_A1.toString()), List.of("TENANT_ADMIN"));
        String managerToken = signJwt(TENANT_A.toString(), List.of(VENUE_A1.toString()), List.of("VENUE_MANAGER"));

        // Non-AI_ADMIN -> 403
        mockMvc.perform(get("/api/v1/staff/ai/flags")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isForbidden());

        // Missing location row defaults to OFF (false)
        mockMvc.perform(get("/api/v1/staff/ai/flags?locationId=" + VENUE_A1)
                        .header("Authorization", "Bearer " + tenantAdminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.flags['ai.routing']").value(false))
                .andExpect(jsonPath("$.flags['ai.recommendations']").value(false))
                .andExpect(jsonPath("$.flags['ai.chat']").value(false));

        // Update valid flag -> saved + AI_FLAG_CHANGED audited
        mockMvc.perform(put("/api/v1/staff/ai/flags")
                        .header("Authorization", "Bearer " + tenantAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"locationId":"%s","flag":"ai.routing","enabled":true}
                                """.formatted(VENUE_A1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.flags['ai.routing']").value(true));

        verify(auditPort).record(argThat(a -> "AI_FLAG_CHANGED".equals(a.eventType())));

        // Invalid flag -> 400
        mockMvc.perform(put("/api/v1/staff/ai/flags")
                        .header("Authorization", "Bearer " + tenantAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"locationId":"%s","flag":"ai.unknown","enabled":true}
                                """.formatted(VENUE_A1)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // Cross-tenant locationId -> 404
        mockMvc.perform(put("/api/v1/staff/ai/flags")
                        .header("Authorization", "Bearer " + tenantAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"locationId":"%s","flag":"ai.routing","enabled":true}
                                """.formatted(VENUE_B1)))
                .andExpect(status().isNotFound());
    }

    @Test
    void locationSettingsValidateInputsEnforceScopeAndAuditChanges() throws Exception {
        var locA1 = new LocationDirectoryPort.LocationInfo(VENUE_A1, TENANT_A, "A1", "Asia/Kolkata");
        var locA2 = new LocationDirectoryPort.LocationInfo(VENUE_A2, TENANT_A, "A2", "Asia/Kolkata");
        when(locationDirectoryPort.findByTenantAndId(TENANT_A, VENUE_A1)).thenReturn(Optional.of(locA1));
        when(locationDirectoryPort.findByTenantAndId(TENANT_A, VENUE_A2)).thenReturn(Optional.of(locA2));
        when(locationDirectoryPort.findByTenantAndId(TENANT_A, VENUE_B1)).thenReturn(Optional.empty());

        String managerA1Token = signJwt(TENANT_A.toString(), List.of(VENUE_A1.toString()), List.of("VENUE_MANAGER"));
        String supervisorToken = signJwt(TENANT_A.toString(), List.of(VENUE_A1.toString()), List.of("SUPERVISOR"));

        // Lacks SETTINGS_MANAGE -> 403
        mockMvc.perform(get("/api/v1/staff/settings/location?locationId=" + VENUE_A1)
                        .header("Authorization", "Bearer " + supervisorToken))
                .andExpect(status().isForbidden());

        // Different venue in same tenant -> 403
        mockMvc.perform(get("/api/v1/staff/settings/location?locationId=" + VENUE_A2)
                        .header("Authorization", "Bearer " + managerA1Token))
                .andExpect(status().isForbidden());

        // Cross-tenant -> 404
        mockMvc.perform(get("/api/v1/staff/settings/location?locationId=" + VENUE_B1)
                        .header("Authorization", "Bearer " + managerA1Token))
                .andExpect(status().isNotFound());

        // Valid update
        mockMvc.perform(put("/api/v1/staff/settings/location")
                        .header("Authorization", "Bearer " + managerA1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"locationId":"%s","offlineSettlementEnabled":true,"refundWindowDays":14,"autoLogoutTrigger":"TRANSACTION_COMPLETE","orderCutoffRule":"UNTIL_ACCEPTED","paymentMode":"PAY_ANY_TIME"}
                                """.formatted(VENUE_A1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.offlineSettlementEnabled").value(true))
                .andExpect(jsonPath("$.refundWindowDays").value(14));

        verify(auditPort).record(argThat(a -> "SETTINGS_CHANGED".equals(a.eventType())));

        // Invalid refundWindowDays (91) -> 400
        mockMvc.perform(put("/api/v1/staff/settings/location")
                        .header("Authorization", "Bearer " + managerA1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"locationId":"%s","offlineSettlementEnabled":false,"refundWindowDays":91,"autoLogoutTrigger":"TRANSACTION_COMPLETE","orderCutoffRule":"UNTIL_ACCEPTED"}
                                """.formatted(VENUE_A1)))
                .andExpect(status().isBadRequest());

        // Read-only paymentMode changed -> 400
        mockMvc.perform(put("/api/v1/staff/settings/location")
                        .header("Authorization", "Bearer " + managerA1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"locationId":"%s","offlineSettlementEnabled":false,"refundWindowDays":7,"autoLogoutTrigger":"TRANSACTION_COMPLETE","orderCutoffRule":"UNTIL_ACCEPTED","paymentMode":"PAY_BEFORE_ACCEPT"}
                                """.formatted(VENUE_A1)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void tOps04_supervisorCloseRefusesProcessingUnlessNotCapturedAndAuditsRecovery() throws Exception {
        CustomerSession active = CustomerSession.newPending(
                UUID.randomUUID(), TENANT_A, VENUE_A1, RESOURCE_1,
                "c".repeat(64), "+91 ****** 7777",
                Instant.now().minusSeconds(120), Instant.now().plusSeconds(21600)
        );
        active.applyTransition(SessionState.PENDING_STAFF_CONFIRMATION, null, null, Instant.now().minusSeconds(120));
        active.applyTransition(SessionState.ACTIVE, null, UUID.randomUUID(), Instant.now().minusSeconds(60));
        sessionRepository.saveAndFlush(active);

        String supervisorToken = signJwt(TENANT_A.toString(), List.of(VENUE_A1.toString()), List.of("SUPERVISOR"));
        String staffToken = signJwt(TENANT_A.toString(), List.of(VENUE_A1.toString()), List.of("STAFF"));

        // STAFF lacks OPS_RECOVER -> 403
        mockMvc.perform(post("/api/v1/staff/sessions/{id}/close", active.getId())
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Table left\"}"))
                .andExpect(status().isForbidden());

        // Processing payment + UNKNOWN resolution -> 409 PAYMENT_IN_FLIGHT
        when(paymentStatusQueryPort.hasProcessingPayment(active.getId())).thenReturn(true);
        when(paymentStatusQueryPort.resolveBeforeClose(TENANT_A, active.getId()))
                .thenReturn(PaymentStatusQueryPort.BeforeCloseResolution.UNKNOWN);

        mockMvc.perform(post("/api/v1/staff/sessions/{id}/close", active.getId())
                        .header("Authorization", "Bearer " + supervisorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Table left\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PAYMENT_IN_FLIGHT"));

        // Provider confirms NOT_CAPTURED & clears PROCESSING -> closes session and writes RECOVERY_ACTION audit
        when(paymentStatusQueryPort.resolveBeforeClose(TENANT_A, active.getId())).thenAnswer(inv -> {
            when(paymentStatusQueryPort.hasProcessingPayment(active.getId())).thenReturn(false);
            return PaymentStatusQueryPort.BeforeCloseResolution.NOT_CAPTURED;
        });

        mockMvc.perform(post("/api/v1/staff/sessions/{id}/close", active.getId())
                        .header("Authorization", "Bearer " + supervisorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Abandoned checkout verified\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("CLOSED"))
                .andExpect(jsonPath("$.endReason").value(EndReason.REVOKED.name()));

        verify(auditPort).record(argThat(a ->
                "RECOVERY_ACTION".equals(a.eventType())
                        && "Abandoned checkout verified".equals(a.details().get("reason"))
        ));

        // Cross-tenant close -> 404
        String tenantBSupervisor = signJwt(TENANT_B.toString(), List.of(VENUE_B1.toString()), List.of("SUPERVISOR"));
        mockMvc.perform(post("/api/v1/staff/sessions/{id}/close", active.getId())
                        .header("Authorization", "Bearer " + tenantBSupervisor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Cross tenant probe\"}"))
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
