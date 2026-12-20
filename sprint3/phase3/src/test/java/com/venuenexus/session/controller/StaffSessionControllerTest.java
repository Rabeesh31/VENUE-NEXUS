package com.venuenexus.session.controller;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.venuenexus.common.ApiException;
import com.venuenexus.common.ErrorCode;
import com.venuenexus.common.GlobalExceptionHandler;
import com.venuenexus.common.TraceIdFilter;
import com.venuenexus.security.SecurityConfig;
import com.venuenexus.security.StaffAccessPolicy;
import com.venuenexus.session.api.EndReason;
import com.venuenexus.session.api.RejectReason;
import com.venuenexus.session.api.SessionState;
import com.venuenexus.session.api.SessionView;
import com.venuenexus.session.service.SessionServiceImpl;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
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
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = StaffSessionController.class)
@ActiveProfiles("test")
@Import({
        SecurityConfig.class,
        StaffAccessPolicy.class,
        StaffSessionController.class,
        TraceIdFilter.class,
        GlobalExceptionHandler.class,
        StaffSessionControllerTest.TestSecurityBeans.class
})
class StaffSessionControllerTest {

    private static final String ISSUER = "http://localhost:8081/realms/venue-nexus";
    private static final UUID TENANT_A = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID VENUE_A1 = UUID.fromString("aaaa1111-1111-1111-1111-111111111111");
    private static final UUID RESOURCE_1 = UUID.fromString("cccc1111-1111-1111-1111-111111111111");
    private static final UUID STAFF_SUB = UUID.fromString("10000000-0000-0000-0000-000000000103");
    private static final KeyPair KEY_PAIR = generateRsaKeyPair();

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private SessionServiceImpl sessionService;

    @Test
    void listPendingReturnsPaginatedItemsAndRejectsPlatformAdmin() throws Exception {
        UUID sid = UUID.randomUUID();
        Instant requestedAt = Instant.parse("2026-12-08T10:00:00Z");
        when(sessionService.listPending(any(), eq(0), eq(50)))
                .thenReturn(new PendingSessionPage(
                        List.of(new PendingSessionItem(sid, "Table 7", requestedAt, "+91 ****** 3210")),
                        0, 50, 1L, 1
                ));

        String waiterToken = signJwt(STAFF_SUB.toString(), TENANT_A.toString(), List.of(VENUE_A1.toString()), List.of("STAFF"));
        mockMvc.perform(get("/api/v1/staff/sessions/pending?page=0&size=50")
                        .header("Authorization", "Bearer " + waiterToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].sessionId").value(sid.toString()))
                .andExpect(jsonPath("$.items[0].tableName").value("Table 7"))
                .andExpect(jsonPath("$.items[0].mobileMasked").value("+91 ****** 3210"));

        String platformToken = signJwt("10000000-0000-0000-0000-000000000001", null, null, List.of("PLATFORM_ADMIN"));
        mockMvc.perform(get("/api/v1/staff/sessions/pending")
                        .header("Authorization", "Bearer " + platformToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void confirmAndRejectDelegateToSessionServiceAndMapConflictsAnd404() throws Exception {
        UUID sid = UUID.randomUUID();
        Instant now = Instant.parse("2026-12-08T10:05:00Z");
        String waiterToken = signJwt(STAFF_SUB.toString(), TENANT_A.toString(), List.of(VENUE_A1.toString()), List.of("STAFF"));

        SessionView activeView = new SessionView(
                sid, TENANT_A, VENUE_A1, RESOURCE_1, "+91 ****** 3210",
                SessionState.ACTIVE, null, STAFF_SUB, now.minusSeconds(60), now, now, now.plusSeconds(21600), null
        );
        when(sessionService.confirm(eq(TENANT_A), eq(sid), any())).thenReturn(activeView);

        mockMvc.perform(post("/api/v1/staff/sessions/{id}/confirm", sid)
                        .header("Authorization", "Bearer " + waiterToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("ACTIVE"))
                .andExpect(jsonPath("$.confirmedBy").value(STAFF_SUB.toString()));

        UUID missingId = UUID.randomUUID();
        when(sessionService.confirm(eq(TENANT_A), eq(missingId), any()))
                .thenThrow(new ApiException(ErrorCode.SESSION_NOT_FOUND, "Session not found"));
        mockMvc.perform(post("/api/v1/staff/sessions/{id}/confirm", missingId)
                        .header("Authorization", "Bearer " + waiterToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SESSION_NOT_FOUND"));

        UUID racedId = UUID.randomUUID();
        when(sessionService.confirm(eq(TENANT_A), eq(racedId), any()))
                .thenThrow(new ApiException(ErrorCode.INVALID_TRANSITION, "Already handled"));
        mockMvc.perform(post("/api/v1/staff/sessions/{id}/confirm", racedId)
                        .header("Authorization", "Bearer " + waiterToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_TRANSITION"))
                .andExpect(jsonPath("$.message").value("Already handled"));

        SessionView rejectedView = new SessionView(
                sid, TENANT_A, VENUE_A1, RESOURCE_1, "+91 ****** 3210",
                SessionState.CLOSED, EndReason.REJECTED, null, now.minusSeconds(60), null, now, now.plusSeconds(21600), now
        );
        when(sessionService.reject(eq(TENANT_A), eq(sid), any(), any())).thenReturn(rejectedView);

        mockMvc.perform(post("/api/v1/staff/sessions/{id}/reject", sid)
                        .header("Authorization", "Bearer " + waiterToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"WRONG_TABLE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("CLOSED"))
                .andExpect(jsonPath("$.endReason").value("REJECTED"));
        verify(sessionService).reject(eq(TENANT_A), eq(sid), any(), eq(RejectReason.WRONG_TABLE));

        mockMvc.perform(post("/api/v1/staff/sessions/{id}/reject", sid)
                        .header("Authorization", "Bearer " + waiterToken))
                .andExpect(status().isOk());
        verify(sessionService).reject(eq(TENANT_A), eq(sid), any(), eq(null));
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

    private static String signJwt(String subject, String tenantId, List<String> venueIds, List<String> roles) throws Exception {
        JWTClaimsSet.Builder claims = new JWTClaimsSet.Builder()
                .issuer(ISSUER)
                .subject(subject)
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

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestBootApp {
    }

    @TestConfiguration
    static class TestSecurityBeans {
        @Bean
        JwtDecoder jwtDecoder() {
            NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey((RSAPublicKey) KEY_PAIR.getPublic()).build();
            decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(ISSUER));
            return decoder;
        }
    }
}
