package com.venuenexus.security;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.venuenexus.common.GlobalExceptionHandler;
import com.venuenexus.common.TraceIdFilter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = StaffSecurityAndTenantIsolationTest.TestProbeController.class)
@ActiveProfiles("test")
@Import({
        SecurityConfig.class,
        StaffAccessPolicy.class,
        TraceIdFilter.class,
        GlobalExceptionHandler.class,
        StaffSecurityAndTenantIsolationTest.TestSecurityBeans.class,
        StaffSecurityAndTenantIsolationTest.TestProbeController.class
})
class StaffSecurityAndTenantIsolationTest {

    private static final String ISSUER = "http://localhost:8081/realms/venue-nexus";
    private static final UUID TENANT_A = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID TENANT_B = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID VENUE_A1 = UUID.fromString("aaaa1111-1111-1111-1111-111111111111");
    private static final UUID VENUE_A2 = UUID.fromString("aaaa2222-2222-2222-2222-222222222222");

    private static final KeyPair KEY_PAIR = generateRsaKeyPair();
    private static final KeyPair OTHER_KEY_PAIR = generateRsaKeyPair();

    @Autowired
    private MockMvc mockMvc;

    @AfterEach
    void verifyContextsCleared() {
        assertThat(TenantContext.get()).isEmpty();
        assertThat(ScopeContext.get()).isEmpty();
    }

    @Test
    void tidp02_tenantBTokenCannotReadTenantASessionsReturns404() throws Exception {
        String tenantBStaffToken = signJwt(
                KEY_PAIR,
                ISSUER,
                Instant.now().plusSeconds(300),
                "10000000-0000-0000-0000-000000000203",
                TENANT_B.toString(),
                List.of("bbbb1111-1111-1111-1111-111111111111"),
                List.of("STAFF")
        );

        mockMvc.perform(get("/api/v1/staff/test-sessions/{tenantId}/{venueId}", TENANT_A, VENUE_A1)
                        .header("Authorization", "Bearer " + tenantBStaffToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SESSION_NOT_FOUND"));
    }

    @Test
    void tidp02_platformAdminGets403OnSessionEndpoints() throws Exception {
        String platformToken = signJwt(
                KEY_PAIR,
                ISSUER,
                Instant.now().plusSeconds(300),
                "10000000-0000-0000-0000-000000000001",
                null,
                null,
                List.of("PLATFORM_ADMIN")
        );

        mockMvc.perform(get("/api/v1/staff/test-sessions/{tenantId}/{venueId}", TENANT_A, VENUE_A1)
                        .header("Authorization", "Bearer " + platformToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void tidp02_venueScopedStaffCannotAccessOtherVenueInSameTenant() throws Exception {
        String staffA1Token = signJwt(
                KEY_PAIR,
                ISSUER,
                Instant.now().plusSeconds(300),
                "10000000-0000-0000-0000-000000000103",
                TENANT_A.toString(),
                List.of(VENUE_A1.toString()),
                List.of("STAFF")
        );

        mockMvc.perform(get("/api/v1/staff/test-sessions/{tenantId}/{venueId}", TENANT_A, VENUE_A1)
                        .header("Authorization", "Bearer " + staffA1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tenantId").value(TENANT_A.toString()));

        mockMvc.perform(get("/api/v1/staff/test-sessions/{tenantId}/{venueId}", TENANT_A, VENUE_A2)
                        .header("Authorization", "Bearer " + staffA1Token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void tenantAdminCanAccessAllVenuesOfOwnTenantOnly() throws Exception {
        String tenantAAdminToken = signJwt(
                KEY_PAIR,
                ISSUER,
                Instant.now().plusSeconds(300),
                "10000000-0000-0000-0000-000000000101",
                TENANT_A.toString(),
                null,
                List.of("TENANT_ADMIN")
        );

        mockMvc.perform(get("/api/v1/staff/test-sessions/{tenantId}/{venueId}", TENANT_A, VENUE_A2)
                        .header("Authorization", "Bearer " + tenantAAdminToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/staff/test-sessions/{tenantId}/{venueId}", TENANT_B, "bbbb1111-1111-1111-1111-111111111111")
                        .header("Authorization", "Bearer " + tenantAAdminToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SESSION_NOT_FOUND"));
    }

    @Test
    void rejectsExpiredTamperedWrongIssuerAndMissingTenantTokens() throws Exception {
        String expired = signJwt(
                KEY_PAIR, ISSUER, Instant.now().minusSeconds(60),
                "10000000-0000-0000-0000-000000000103", TENANT_A.toString(), List.of(VENUE_A1.toString()), List.of("STAFF")
        );
        String wrongKey = signJwt(
                OTHER_KEY_PAIR, ISSUER, Instant.now().plusSeconds(300),
                "10000000-0000-0000-0000-000000000103", TENANT_A.toString(), List.of(VENUE_A1.toString()), List.of("STAFF")
        );
        String wrongIssuer = signJwt(
                KEY_PAIR, "http://evil.example/realms/venue-nexus", Instant.now().plusSeconds(300),
                "10000000-0000-0000-0000-000000000103", TENANT_A.toString(), List.of(VENUE_A1.toString()), List.of("STAFF")
        );
        String missingTenant = signJwt(
                KEY_PAIR, ISSUER, Instant.now().plusSeconds(300),
                "10000000-0000-0000-0000-000000000103", null, List.of(VENUE_A1.toString()), List.of("STAFF")
        );

        for (String token : List.of(expired, wrongKey, wrongIssuer, missingTenant)) {
            mockMvc.perform(get("/api/v1/staff/test-sessions/{tenantId}/{venueId}", TENANT_A, VENUE_A1)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        }
    }

    @Test
    void deniesCustomerAndUnknownRoutesByDefaultAndAllowsHealth() throws Exception {
        mockMvc.perform(get("/api/v1/customer/test-ping"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        mockMvc.perform(get("/api/v1/unknown/route"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk());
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

    private static String signJwt(
            KeyPair keyPair,
            String issuer,
            Instant expiresAt,
            String subject,
            String tenantId,
            List<String> venueIds,
            List<String> roles
    ) throws Exception {
        JWTClaimsSet.Builder claims = new JWTClaimsSet.Builder()
                .issuer(issuer)
                .subject(subject)
                .issueTime(Date.from(Instant.now().minusSeconds(10)))
                .expirationTime(Date.from(expiresAt))
                .claim("roles", roles);
        if (tenantId != null) {
            claims.claim("tenant_id", tenantId);
        }
        if (venueIds != null) {
            claims.claim("venue_ids", venueIds);
        }
        SignedJWT signedJwt = new SignedJWT(
                new JWSHeader(JWSAlgorithm.RS256),
                claims.build()
        );
        signedJwt.sign(new RSASSASigner((RSAPrivateKey) keyPair.getPrivate()));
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

    @RestController
    static class TestProbeController {

        private final StaffAccessPolicy accessPolicy;

        TestProbeController(StaffAccessPolicy accessPolicy) {
            this.accessPolicy = accessPolicy;
        }

        @GetMapping("/api/v1/staff/test-sessions/{tenantId}/{venueId}")
        @PreAuthorize("hasAnyRole('TENANT_ADMIN','VENUE_MANAGER','SUPERVISOR','STAFF')")
        Map<String, String> checkSessionScope(
                @PathVariable UUID tenantId,
                @PathVariable UUID venueId
        ) {
            ScopeContext.ScopePrincipal principal = ScopeContext.require();
            accessPolicy.assertCanActOnVenueSession(principal.toStaffActor(), tenantId, venueId);
            return Map.of(
                    "tenantId", TenantContext.requireTenantId().toString(),
                    "venueId", venueId.toString()
            );
        }

        @GetMapping("/api/v1/customer/test-ping")
        Map<String, String> customerPing() {
            return Map.of("status", "ok");
        }

        @GetMapping("/actuator/health")
        Map<String, String> health() {
            return Map.of("status", "UP");
        }
    }
}
