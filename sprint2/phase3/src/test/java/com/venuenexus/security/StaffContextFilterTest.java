package com.venuenexus.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StaffContextFilterTest {

    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
    private final StaffContextFilter filter = new StaffContextFilter(new ApiSecurityErrorWriter(objectMapper));

    @AfterEach
    void cleanContexts() {
        SecurityContextHolder.clearContext();
        TenantContext.clear();
        ScopeContext.clear();
    }

    @Test
    void populatesAndClearsTenantAndScopeContextsForVenueStaff() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        UUID venueId = UUID.randomUUID();

        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .subject(userId.toString())
                .claim("tenant_id", tenantId.toString())
                .claim("venue_ids", List.of(venueId.toString()))
                .claim("roles", List.of("STAFF"))
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .build();
        JwtAuthenticationToken auth = (JwtAuthenticationToken) new KeycloakJwtAuthenticationConverter().convert(jwt);
        SecurityContextHolder.getContext().setAuthentication(auth);

        AtomicReference<UUID> seenTenant = new AtomicReference<>();
        AtomicReference<ScopeContext.ScopePrincipal> seenScope = new AtomicReference<>();
        FilterChain chain = (req, res) -> {
            seenTenant.set(TenantContext.get().orElse(null));
            seenScope.set(ScopeContext.get().orElse(null));
        };

        filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), chain);

        assertThat(seenTenant.get()).isEqualTo(tenantId);
        assertThat(seenScope.get()).isNotNull();
        assertThat(seenScope.get().userId()).isEqualTo(userId);
        assertThat(seenScope.get().venueIds()).containsExactly(venueId);
        assertThat(TenantContext.get()).isEmpty();
        assertThat(ScopeContext.get()).isEmpty();
    }

    @Test
    void rejectsNonPlatformRoleWithoutTenantId() throws Exception {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .subject(UUID.randomUUID().toString())
                .claim("roles", List.of("VENUE_MANAGER"))
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .build();
        SecurityContextHolder.getContext().setAuthentication(
                new KeycloakJwtAuthenticationConverter().convert(jwt)
        );

        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(new MockHttpServletRequest(), response, (req, res) -> {
            throw new AssertionError("Downstream chain must not execute");
        });

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentAsString()).contains("UNAUTHORIZED");
        assertThat(TenantContext.get()).isEmpty();
        assertThat(ScopeContext.get()).isEmpty();
    }

    @Test
    void clearsContextsEvenWhenDownstreamThrows() {
        UUID tenantId = UUID.randomUUID();
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .subject(UUID.randomUUID().toString())
                .claim("tenant_id", tenantId.toString())
                .claim("roles", List.of("TENANT_ADMIN"))
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .build();
        SecurityContextHolder.getContext().setAuthentication(
                new KeycloakJwtAuthenticationConverter().convert(jwt)
        );

        assertThatThrownBy(() -> filter.doFilter(
                new MockHttpServletRequest(),
                new MockHttpServletResponse(),
                (req, res) -> {
                    assertThat(TenantContext.get()).contains(tenantId);
                    throw new IllegalStateException("downstream failure");
                }
        )).isInstanceOf(IllegalStateException.class);

        assertThat(TenantContext.get()).isEmpty();
        assertThat(ScopeContext.get()).isEmpty();
    }
}
