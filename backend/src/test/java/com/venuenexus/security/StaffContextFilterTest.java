package com.venuenexus.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.venuenexus.security.context.CurrentStaff;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class StaffContextFilterTest {

    private final ApiSecurityErrorWriter errorWriter =
            new ApiSecurityErrorWriter(new ObjectMapper().registerModule(new JavaTimeModule()));
    private final KeycloakJwtAuthenticationConverter converter = new KeycloakJwtAuthenticationConverter();

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        TenantContext.clear();
        ScopeContext.clear();
        com.venuenexus.security.context.TenantContext.clear();
        com.venuenexus.security.context.ScopeContext.clear();
        CurrentStaff.clear();
    }

    @Test
    void populatesBothContextSetsAndClearsInFinally() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        UUID venueId = UUID.randomUUID();

        Jwt jwt = Jwt.withTokenValue("tok")
                .header("alg", "RS256")
                .subject(userId.toString())
                .claim("roles", List.of("VENUE_MANAGER"))
                .claim("tenant_id", tenantId.toString())
                .claim("venue_ids", List.of(venueId.toString()))
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .build();

        SecurityContextHolder.getContext().setAuthentication(converter.convert(jwt));
        StaffContextFilter filter = new StaffContextFilter(errorWriter);

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/staff/me");
        MockHttpServletResponse res = new MockHttpServletResponse();
        final UUID[] seenTenant1 = new UUID[1];
        final UUID[] seenTenant2 = new UUID[1];
        final UUID[] seenStaff = new UUID[1];

        filter.doFilter(req, res, (request, response) -> {
            seenTenant1[0] = TenantContext.get();
            seenTenant2[0] = com.venuenexus.security.context.TenantContext.getTenantId();
            seenStaff[0] = CurrentStaff.get().userId();
        });

        assertThat(seenTenant1[0]).isEqualTo(tenantId);
        assertThat(seenTenant2[0]).isEqualTo(tenantId);
        assertThat(seenStaff[0]).isEqualTo(userId);
        assertThat(TenantContext.get()).isNull();
        assertThat(ScopeContext.get()).isNull();
        assertThat(com.venuenexus.security.context.TenantContext.getTenantId()).isNull();
        assertThat(com.venuenexus.security.context.ScopeContext.get()).isNull();
        assertThat(CurrentStaff.get()).isNull();
    }

    @Test
    void rejectsPlatformAdminWithTenantId() throws Exception {
        Jwt jwt = Jwt.withTokenValue("tok")
                .header("alg", "RS256")
                .subject(UUID.randomUUID().toString())
                .claim("roles", List.of("PLATFORM_ADMIN"))
                .claim("tenant_id", UUID.randomUUID().toString())
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .build();

        SecurityContextHolder.getContext().setAuthentication(converter.convert(jwt));
        StaffContextFilter filter = new StaffContextFilter(errorWriter);
        MockHttpServletResponse res = new MockHttpServletResponse();
        filter.doFilter(new MockHttpServletRequest("GET", "/api/v1/staff/me"), res, new MockFilterChain());

        assertThat(res.getStatus()).isEqualTo(401);
    }

    @Test
    void rejectsNonPlatformRoleWithoutTenantId() throws Exception {
        Jwt jwt = Jwt.withTokenValue("tok")
                .header("alg", "RS256")
                .subject(UUID.randomUUID().toString())
                .claim("roles", List.of("STAFF"))
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .build();

        SecurityContextHolder.getContext().setAuthentication(converter.convert(jwt));
        StaffContextFilter filter = new StaffContextFilter(errorWriter);
        MockHttpServletResponse res = new MockHttpServletResponse();
        filter.doFilter(new MockHttpServletRequest("GET", "/api/v1/staff/me"), res, new MockFilterChain());

        assertThat(res.getStatus()).isEqualTo(401);
    }

    @Test
    void rejectsUnknownRoleAndDisabledUser() throws Exception {
        Jwt unknownRoleJwt = Jwt.withTokenValue("tok")
                .header("alg", "RS256")
                .subject(UUID.randomUUID().toString())
                .claim("roles", List.of("STAFF", "SUPER_HACKER"))
                .claim("tenant_id", UUID.randomUUID().toString())
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .build();

        SecurityContextHolder.getContext().setAuthentication(converter.convert(unknownRoleJwt));
        MockHttpServletResponse res1 = new MockHttpServletResponse();
        new StaffContextFilter(errorWriter).doFilter(new MockHttpServletRequest("GET", "/api/v1/staff/me"), res1, new MockFilterChain());
        assertThat(res1.getStatus()).isEqualTo(401);

        Jwt validJwt = Jwt.withTokenValue("tok")
                .header("alg", "RS256")
                .subject(UUID.randomUUID().toString())
                .claim("roles", List.of("STAFF"))
                .claim("tenant_id", UUID.randomUUID().toString())
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .build();

        SecurityContextHolder.getContext().setAuthentication(converter.convert(validJwt));
        MockHttpServletResponse res2 = new MockHttpServletResponse();
        new StaffContextFilter(errorWriter, id -> false)
                .doFilter(new MockHttpServletRequest("GET", "/api/v1/staff/me"), res2, new MockFilterChain());
        assertThat(res2.getStatus()).isEqualTo(401);
    }
}
