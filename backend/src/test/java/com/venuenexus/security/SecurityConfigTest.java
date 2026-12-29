package com.venuenexus.security;

import com.venuenexus.VenueNexusApplication;
import com.venuenexus.common.filter.TraceIdFilter;
import com.venuenexus.session.entity.CustomerSession;
import com.venuenexus.session.entity.SessionState;
import com.venuenexus.session.repository.CustomerSessionRepository;
import io.swagger.v3.oas.models.OpenAPI;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(classes = VenueNexusApplication.class)
@AutoConfigureMockMvc
class SecurityConfigTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CorsConfigurationSource corsConfigurationSource;

    @Autowired
    private OpenAPI openAPI;

    @Autowired
    private CustomerSessionRepository customerSessions;

    @Test
    void testUnauthenticatedCallToProtectedRoute_Returns401Json_T53() throws Exception {
        mockMvc.perform(get("/api/v1/protected-data"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().exists(TraceIdFilter.TRACE_HEADER))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.code").value("AUTH_TOKEN_INVALID"))
                .andExpect(jsonPath("$.message").value("Authentication token is invalid or malformed."))
                .andExpect(jsonPath("$.traceId").exists());
    }

    @Test
    @Transactional
    void customerRouteRequiresAnActivePersistedSessionAndIgnoresScopeHeaders() throws Exception {
        UUID tenantId = UUID.randomUUID();
        CustomerSession session = new CustomerSession();
        session.setTenantId(tenantId);
        session.setVenueId(UUID.randomUUID());
        session.setResourceId(UUID.randomUUID());
        session.setMobileHash("a".repeat(64));
        session.setState(SessionState.ACTIVE);
        session.setLastActivityAt(OffsetDateTime.now(ZoneOffset.UTC));
        session.setExpiresAt(OffsetDateTime.now(ZoneOffset.UTC).plusHours(1));
        UUID sessionId = customerSessions.save(session).getId();
        customerSessions.flush();
        assertThat(customerSessions.findByIdAndStateAndExpiresAtAfterAndEndedAtIsNull(
                sessionId, SessionState.ACTIVE, OffsetDateTime.now(ZoneOffset.UTC))).isPresent();

        mockMvc.perform(get("/api/v1/customer/protected-route")
                        .header("X-Session-Id", sessionId)
                        .header("X-Tenant-Id", UUID.randomUUID())
                        .header("X-Actor-Role", "TENANT_ADMIN"))
                .andExpect(status().isNotFound()); // Authenticated; no controller is registered for this test path.

        mockMvc.perform(get("/api/v1/customer/protected-route")
                        .header("X-Session-Id", UUID.randomUUID())
                        .header("X-Tenant-Id", tenantId))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_TOKEN_INVALID"));
    }

    @Test
    void testUnlistedRoute_DeniedByDefault_T52() throws Exception {
        // Any request outside the permitAll whitelist is denied by default
        mockMvc.perform(get("/random-unlisted-endpoint"))
                .andExpect(status().isUnauthorized()); // Or 403 depending on auth state
    }

    @Test
    void testCorsPreflight_ExposesXTraceId_T63() throws Exception {
        mockMvc.perform(options("/api/v1/auth/login")
                        .header("Origin", "http://localhost:3000")
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "Authorization,Content-Type,X-Trace-Id"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:3000"))
                .andExpect(header().string("Access-Control-Expose-Headers", "X-Trace-Id"));
    }

    @Test
    void testCorsConfigurationSource_Settings() {
        org.springframework.mock.web.MockHttpServletRequest request =
                new org.springframework.mock.web.MockHttpServletRequest("GET", "/api/v1/auth/login");
        CorsConfiguration config = corsConfigurationSource.getCorsConfiguration(request);
        assertThat(config).isNotNull();
        assertThat(config.getAllowedOrigins()).contains("http://localhost:3000");
        assertThat(config.getExposedHeaders()).contains("X-Trace-Id");
        assertThat(config.getAllowedHeaders()).contains("Authorization", "Content-Type", "Idempotency-Key");
        assertThat(config.getAllowCredentials()).isTrue();
    }

    @Test
    void testOpenApiConfiguration_RegistersBearerAuth() {
        assertThat(openAPI).isNotNull();
        assertThat(openAPI.getComponents().getSecuritySchemes()).containsKey("bearerAuth");
        var scheme = openAPI.getComponents().getSecuritySchemes().get("bearerAuth");
        assertThat(scheme.getType().toString()).isEqualToIgnoringCase("HTTP");
        assertThat(scheme.getScheme()).isEqualToIgnoringCase("bearer");
        assertThat(scheme.getBearerFormat()).isEqualTo("JWT");
    }
}
