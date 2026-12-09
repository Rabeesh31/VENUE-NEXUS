package com.venuenexus.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class RealmExportTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void realmExportContainsRequiredRolesClientsMappersAndDemoUsersWithoutSecrets() throws Exception {
        Path realmPath = Path.of("infra", "keycloak", "realm-venue-nexus.json");
        assertThat(realmPath).exists();

        String rawJson = Files.readString(realmPath);
        JsonNode root = objectMapper.readTree(rawJson);

        assertThat(root.path("realm").asText()).isEqualTo("venue-nexus");
        assertThat(root.path("enabled").asBoolean()).isTrue();
        assertThat(root.path("revokeRefreshToken").asBoolean()).isTrue();
        assertThat(root.path("refreshTokenMaxReuse").asInt()).isZero();

        Set<String> roleNames = new HashSet<>();
        for (JsonNode role : root.path("roles").path("realm")) {
            roleNames.add(role.path("name").asText());
        }
        assertThat(roleNames).containsExactlyInAnyOrder(
                "PLATFORM_ADMIN", "TENANT_ADMIN", "VENUE_MANAGER", "SUPERVISOR", "STAFF"
        );

        Map<String, JsonNode> clients = new HashMap<>();
        for (JsonNode client : root.path("clients")) {
            clients.put(client.path("clientId").asText(), client);
        }
        assertThat(clients).containsKeys("staff-mobile", "staff-web");

        JsonNode mobile = clients.get("staff-mobile");
        assertThat(mobile.path("publicClient").asBoolean()).isTrue();
        assertThat(mobile.path("standardFlowEnabled").asBoolean()).isTrue();
        assertThat(mobile.path("directAccessGrantsEnabled").asBoolean()).isFalse();
        assertThat(mobile.path("attributes").path("pkce.code.challenge.method").asText()).isEqualTo("S256");

        JsonNode web = clients.get("staff-web");
        assertThat(web.path("publicClient").asBoolean()).isTrue();
        assertThat(web.path("standardFlowEnabled").asBoolean()).isTrue();
        assertThat(web.path("directAccessGrantsEnabled").asBoolean()).isFalse();
        assertThat(web.path("attributes").path("pkce.code.challenge.method").asText()).isEqualTo("S256");
        assertThat(web.path("redirectUris").toString()).contains("http://localhost:5173/*");

        Map<String, JsonNode> mappers = new HashMap<>();
        for (JsonNode scope : root.path("clientScopes")) {
            if ("venue-nexus-claims".equals(scope.path("name").asText())) {
                for (JsonNode mapper : scope.path("protocolMappers")) {
                    mappers.put(mapper.path("config").path("claim.name").asText(), mapper);
                }
            }
        }
        assertThat(mappers).containsKeys("tenant_id", "venue_ids", "roles");
        assertThat(mappers.get("venue_ids").path("config").path("multivalued").asText()).isEqualTo("true");

        Map<String, JsonNode> users = new HashMap<>();
        for (JsonNode user : root.path("users")) {
            String email = user.path("email").asText();
            assertThat(email).endsWith("@example.test");
            for (JsonNode cred : user.path("credentials")) {
                assertThat(cred.path("value").asText()).isEqualTo("${DEMO_USER_PASSWORD}");
                assertThat(cred.path("temporary").asBoolean()).isTrue();
            }
            users.put(email, user);
        }

        assertThat(users).containsKeys(
                "platform.admin@example.test",
                "tenant-a.admin@example.test",
                "tenant-a.manager@example.test",
                "tenant-a.staff@example.test",
                "tenant-b.admin@example.test",
                "tenant-b.manager@example.test",
                "tenant-b.staff@example.test"
        );
        assertThat(users.get("platform.admin@example.test").path("attributes").has("tenant_id")).isFalse();
        assertThat(users.get("tenant-a.staff@example.test").path("attributes").path("tenant_id").get(0).asText())
                .isEqualTo("11111111-1111-1111-1111-111111111111");
    }

    @Test
    void tidp01_privilegedRolesRequireTotpAndBruteForceProtectionIsEnabled() throws Exception {
        JsonNode root = objectMapper.readTree(Files.readString(Path.of("infra", "keycloak", "realm-venue-nexus.json")));

        assertThat(root.path("bruteForceProtected").asBoolean()).isTrue();
        assertThat(root.path("failureFactor").asInt()).isEqualTo(5);
        assertThat(root.path("waitIncrementSeconds").asInt()).isPositive();
        assertThat(root.path("maxFailureWaitSeconds").asInt()).isPositive();

        assertThat(root.path("otpPolicyType").asText()).isEqualTo("totp");
        assertThat(root.path("otpPolicyDigits").asInt()).isEqualTo(6);
        assertThat(root.path("otpPolicyPeriod").asInt()).isEqualTo(30);
        assertThat(root.path("browserFlow").asText()).isEqualTo("venue-nexus-browser");

        Map<String, JsonNode> flows = new HashMap<>();
        for (JsonNode flow : root.path("authenticationFlows")) {
            flows.put(flow.path("alias").asText(), flow);
        }
        assertThat(flows).containsKeys(
                "venue-nexus-browser",
                "venue-nexus-forms",
                "conditional-otp-platform-admin",
                "conditional-otp-tenant-admin",
                "conditional-otp-venue-manager"
        );

        for (String subFlow : Set.of(
                "conditional-otp-platform-admin",
                "conditional-otp-tenant-admin",
                "conditional-otp-venue-manager"
        )) {
            JsonNode executions = flows.get(subFlow).path("authenticationExecutions");
            assertThat(executions).hasSize(2);
            assertThat(executions.get(0).path("authenticator").asText()).isEqualTo("conditional-user-role");
            assertThat(executions.get(0).path("requirement").asText()).isEqualTo("REQUIRED");
            assertThat(executions.get(1).path("authenticator").asText()).isEqualTo("auth-otp-form");
            assertThat(executions.get(1).path("requirement").asText()).isEqualTo("REQUIRED");
        }

        Map<String, String> roleConfigMap = new HashMap<>();
        for (JsonNode cfg : root.path("authenticatorConfig")) {
            roleConfigMap.put(cfg.path("alias").asText(), cfg.path("config").path("condUserRole").asText());
        }
        assertThat(roleConfigMap.values()).containsExactlyInAnyOrder("PLATFORM_ADMIN", "TENANT_ADMIN", "VENUE_MANAGER");

        for (JsonNode user : root.path("users")) {
            String role = user.path("realmRoles").get(0).asText();
            String reqActions = user.path("requiredActions").toString();
            if (Set.of("PLATFORM_ADMIN", "TENANT_ADMIN", "VENUE_MANAGER").contains(role)) {
                assertThat(reqActions).contains("CONFIGURE_TOTP");
            } else {
                assertThat(reqActions).doesNotContain("CONFIGURE_TOTP");
            }
        }
    }
}
