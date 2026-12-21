package com.venuenexus.security;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * T-SEC-02 (Step 3.6): Parameterised test asserting 403 for every role lacking the required
 * permission on every Sprint 3 staff endpoint, plus a check that fails if any Sprint 3
 * {@code /api/v1/staff/**} endpoint is missing from this coverage matrix.
 */
@SpringBootTest(classes = {
        com.venuenexus.VenueNexusPhase3Application.class,
        Sprint3SecurityMatrixTest.TestSecurityConfig.class
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Sprint3SecurityMatrixTest {

    private static final String ISSUER = "http://localhost:8081/realms/venue-nexus";
    private static final UUID TENANT_A = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID VENUE_A1 = UUID.fromString("aaaa1111-1111-1111-1111-111111111111");
    private static final KeyPair KEY_PAIR = generateRsaKeyPair();

    private static final List<EndpointSpec> SPRINT3_ENDPOINTS = List.of(
            new EndpointSpec(
                    HttpMethod.POST,
                    "/api/v1/staff/sessions/{id}/close",
                    "/api/v1/staff/sessions/" + UUID.randomUUID() + "/close",
                    "{\"reason\":\"Recovery close\"}",
                    StaffPermission.OPS_RECOVER
            ),
            new EndpointSpec(
                    HttpMethod.POST,
                    "/api/v1/staff/sessions/{id}/order-view/revoke",
                    "/api/v1/staff/sessions/" + UUID.randomUUID() + "/order-view/revoke",
                    "{\"reason\":\"Lost device\"}",
                    StaffPermission.OPS_RECOVER
            ),
            new EndpointSpec(
                    HttpMethod.GET,
                    "/api/v1/staff/ai/flags",
                    "/api/v1/staff/ai/flags?locationId=" + VENUE_A1,
                    null,
                    StaffPermission.AI_ADMIN
            ),
            new EndpointSpec(
                    HttpMethod.PUT,
                    "/api/v1/staff/ai/flags",
                    "/api/v1/staff/ai/flags",
                    "{\"locationId\":\"" + VENUE_A1 + "\",\"flag\":\"ai.routing\",\"enabled\":true}",
                    StaffPermission.AI_ADMIN
            ),
            new EndpointSpec(
                    HttpMethod.GET,
                    "/api/v1/staff/settings/location",
                    "/api/v1/staff/settings/location?locationId=" + VENUE_A1,
                    null,
                    StaffPermission.SETTINGS_MANAGE
            ),
            new EndpointSpec(
                    HttpMethod.PUT,
                    "/api/v1/staff/settings/location",
                    "/api/v1/staff/settings/location",
                    "{\"locationId\":\"" + VENUE_A1 + "\",\"offlineSettlementEnabled\":false,\"refundWindowDays\":7,\"autoLogoutTrigger\":\"TRANSACTION_COMPLETE\",\"orderCutoffRule\":\"UNTIL_ACCEPTED\"}",
                    StaffPermission.SETTINGS_MANAGE
            ),
            new EndpointSpec(
                    HttpMethod.GET,
                    "/api/v1/staff/ops/live",
                    "/api/v1/staff/ops/live?venueId=" + VENUE_A1,
                    null,
                    StaffPermission.OPS_VIEW
            ),
            new EndpointSpec(
                    HttpMethod.GET,
                    "/api/v1/staff/ops/attention",
                    "/api/v1/staff/ops/attention?venueId=" + VENUE_A1,
                    null,
                    StaffPermission.OPS_VIEW
            ),
            new EndpointSpec(
                    HttpMethod.GET,
                    "/api/v1/staff/notifications",
                    "/api/v1/staff/notifications",
                    null,
                    null // Any venue staff role allowed; PLATFORM_ADMIN denied
            ),
            new EndpointSpec(
                    HttpMethod.POST,
                    "/api/v1/staff/notifications/{id}/read",
                    "/api/v1/staff/notifications/" + UUID.randomUUID() + "/read",
                    null,
                    null // Any venue staff role allowed; PLATFORM_ADMIN denied
            )
    );

    // Sprint 2 endpoints carried over in StaffSessionController
    private static final Set<String> SPRINT2_CARRYOVER_ENDPOINTS = Set.of(
            "GET /api/v1/staff/sessions/pending",
            "POST /api/v1/staff/sessions/{id}/confirm",
            "POST /api/v1/staff/sessions/{id}/reject"
    );

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    @org.springframework.beans.factory.annotation.Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping handlerMapping;

    static Stream<Arguments> unauthorizedRoleCases() {
        return SPRINT3_ENDPOINTS.stream().flatMap(spec ->
                java.util.Arrays.stream(StaffRole.values())
                        .filter(role -> spec.requiredPermission() != null
                                ? !RolePermissionMatrix.hasPermission(role, spec.requiredPermission())
                                : role == StaffRole.PLATFORM_ADMIN)
                        .map(role -> Arguments.of(spec, role))
        );
    }

    @ParameterizedTest(name = "{1} -> 403 on {0}")
    @MethodSource("unauthorizedRoleCases")
    void tSec02_roleWithoutPermissionReceives403(EndpointSpec spec, StaffRole unauthorizedRole) throws Exception {
        String token = signJwt(
                unauthorizedRole == StaffRole.PLATFORM_ADMIN ? null : TENANT_A.toString(),
                unauthorizedRole == StaffRole.PLATFORM_ADMIN || unauthorizedRole == StaffRole.TENANT_ADMIN
                        ? null
                        : List.of(VENUE_A1.toString()),
                List.of(unauthorizedRole.name())
        );

        var req = request(spec.method(), spec.sampleUri())
                .header("Authorization", "Bearer " + token);
        if (spec.bodyJson() != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(spec.bodyJson());
        }

        mockMvc.perform(req)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void everyStaffEndpointInApplicationIsCoveredBySecurityMatrix() {
        Set<String> covered = new HashSet<>(SPRINT2_CARRYOVER_ENDPOINTS);
        for (EndpointSpec spec : SPRINT3_ENDPOINTS) {
            covered.add(spec.method().name() + " " + spec.pattern());
        }

        Set<String> discovered = new HashSet<>();
        for (RequestMappingInfo info : handlerMapping.getHandlerMethods().keySet()) {
            Set<RequestMethod> methods = info.getMethodsCondition().getMethods();
            Set<String> patterns = info.getPatternValues();
            for (String pattern : patterns) {
                if (pattern.startsWith("/api/v1/staff/")) {
                    for (RequestMethod m : methods) {
                        discovered.add(m.name() + " " + pattern);
                    }
                }
            }
        }

        assertThat(discovered).isNotEmpty();
        assertThat(discovered)
                .as("Any new /api/v1/staff/** endpoint must be registered in Sprint3SecurityMatrixTest")
                .isSubsetOf(covered);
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

    record EndpointSpec(
            HttpMethod method,
            String pattern,
            String sampleUri,
            String bodyJson,
            StaffPermission requiredPermission
    ) {
        @Override
        public String toString() {
            return method.name() + " " + pattern;
        }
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
