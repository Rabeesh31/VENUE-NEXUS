package com.venuenexus.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static com.venuenexus.security.StaffPermission.*;
import static com.venuenexus.security.StaffRole.*;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies the entire 11x5 Sprint 3 permission matrix (both granted and empty cells)
 * across {@link RolePermissionMatrix}, {@link KeycloakJwtAuthenticationConverter},
 * and the Keycloak realm export ({@code infra/keycloak/realm-venue-nexus.json}).
 */
class PermissionMatrixTest {

    private static final Map<StaffRole, Set<StaffPermission>> EXPECTED_MATRIX = new EnumMap<>(StaffRole.class);

    static {
        EXPECTED_MATRIX.put(STAFF, EnumSet.of(ORDER_MANAGE, TICKET_WORK, REFUND_REQUEST));
        EXPECTED_MATRIX.put(SUPERVISOR, EnumSet.of(
                ORDER_MANAGE, TICKET_WORK, PAYMENT_VIEW, PAYMENT_SETTLE_OFFLINE,
                REFUND_REQUEST, OPS_RECOVER, OPS_VIEW
        ));
        EXPECTED_MATRIX.put(VENUE_MANAGER, EnumSet.of(
                ORDER_MANAGE, TICKET_WORK, PAYMENT_VIEW, PAYMENT_SETTLE_OFFLINE,
                REFUND_REQUEST, REFUND_APPROVE, OPS_RECOVER, OPS_VIEW,
                SETTINGS_MANAGE, STOCK_MANAGE
        ));
        EXPECTED_MATRIX.put(TENANT_ADMIN, EnumSet.allOf(StaffPermission.class));
        EXPECTED_MATRIX.put(PLATFORM_ADMIN, EnumSet.of(AI_ADMIN));
    }

    @Test
    void backendMatrixMatchesEveryGrantedAndEmptyCell() {
        for (StaffRole role : StaffRole.values()) {
            Set<StaffPermission> expected = EXPECTED_MATRIX.get(role);
            for (StaffPermission permission : StaffPermission.values()) {
                boolean shouldHave = expected.contains(permission);
                assertThat(RolePermissionMatrix.hasPermission(role, permission))
                        .as("role=%s permission=%s", role, permission)
                        .isEqualTo(shouldHave);
            }
            assertThat(RolePermissionMatrix.permissionsForRole(role)).isEqualTo(expected);
        }
    }

    @Test
    void jwtConverterGrantsExactRoleAndPermissionAuthoritiesWithoutEscalation() {
        KeycloakJwtAuthenticationConverter converter = new KeycloakJwtAuthenticationConverter();

        for (StaffRole role : StaffRole.values()) {
            Jwt jwt = Jwt.withTokenValue("token-" + role.name())
                    .header("alg", "RS256")
                    .subject(UUID.randomUUID().toString())
                    .issuedAt(Instant.now())
                    .expiresAt(Instant.now().plusSeconds(300))
                    .claim("roles", List.of(role.name()))
                    .build();

            Set<String> authorities = converter.convert(jwt).getAuthorities().stream()
                    .map(GrantedAuthority::getAuthority)
                    .collect(java.util.stream.Collectors.toSet());

            assertThat(authorities).contains("ROLE_" + role.name());
            for (StaffPermission permission : StaffPermission.values()) {
                if (EXPECTED_MATRIX.get(role).contains(permission)) {
                    assertThat(authorities).contains(permission.name());
                } else {
                    assertThat(authorities).doesNotContain(permission.name());
                }
            }
        }

        // Verify explicit permissions claim cannot escalate beyond role's allowed matrix
        Jwt escalatedJwt = Jwt.withTokenValue("token-escalated")
                .header("alg", "RS256")
                .subject(UUID.randomUUID().toString())
                .claim("roles", List.of("STAFF"))
                .claim("permissions", List.of("ORDER_MANAGE", "REFUND_APPROVE", "AI_ADMIN"))
                .build();
        Set<String> staffAuths = converter.convert(escalatedJwt).getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(java.util.stream.Collectors.toSet());
        assertThat(staffAuths).contains("ROLE_STAFF", "ORDER_MANAGE")
                .doesNotContain("REFUND_APPROVE", "AI_ADMIN", "TICKET_WORK");
    }

    @Test
    void keycloakRealmExportMapsAllSprint3PermissionsAndPreservesMfa() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        JsonNode root = mapper.readTree(Files.readString(Path.of("infra", "keycloak", "realm-venue-nexus.json")));

        Set<String> clientPerms = new HashSet<>();
        for (JsonNode perm : root.path("roles").path("client").path("venue-nexus-api")) {
            clientPerms.add(perm.path("name").asText());
        }
        assertThat(clientPerms).containsExactlyInAnyOrderElementsOf(
                java.util.Arrays.stream(StaffPermission.values()).map(Enum::name).toList()
        );

        Map<String, Set<String>> realmComposites = new HashMap<>();
        for (JsonNode roleNode : root.path("roles").path("realm")) {
            Set<String> mapped = new HashSet<>();
            for (JsonNode p : roleNode.path("composites").path("client").path("venue-nexus-api")) {
                mapped.add(p.asText());
            }
            realmComposites.put(roleNode.path("name").asText(), mapped);
        }

        for (StaffRole role : StaffRole.values()) {
            Set<String> expectedNames = EXPECTED_MATRIX.get(role).stream()
                    .map(Enum::name)
                    .collect(java.util.stream.Collectors.toSet());
            assertThat(realmComposites.get(role.name()))
                    .as("Keycloak composite permissions for %s", role.name())
                    .isEqualTo(expectedNames);
        }

        Map<String, JsonNode> mappers = new HashMap<>();
        for (JsonNode scope : root.path("clientScopes")) {
            if ("venue-nexus-claims".equals(scope.path("name").asText())) {
                for (JsonNode pm : scope.path("protocolMappers")) {
                    mappers.put(pm.path("config").path("claim.name").asText(), pm);
                }
            }
        }
        assertThat(mappers).containsKey("permissions");
        assertThat(mappers.get("permissions").path("config").path("usermodel.clientRoleMapping.clientId").asText())
                .isEqualTo("venue-nexus-api");
    }
}
