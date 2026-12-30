package com.venuenexus.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class RealmExportTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void realmExportMeetsSprint4SecuritySettings() throws Exception {
        Path realmPath = Path.of("infra/keycloak/realm-venue-nexus.json");
        assertThat(Files.exists(realmPath)).isTrue();
        JsonNode root = objectMapper.readTree(Files.readString(realmPath));

        assertThat(root.path("accessTokenLifespan").asInt()).isEqualTo(900);
        assertThat(root.path("ssoSessionIdleTimeout").asInt()).isEqualTo(1800);
        assertThat(root.path("ssoSessionMaxLifespan").asInt()).isEqualTo(28800);
        assertThat(root.path("revokeRefreshToken").asBoolean()).isTrue();
        assertThat(root.path("bruteForceProtected").asBoolean()).isTrue();
        assertThat(root.path("browserFlow").asText()).isEqualTo("venue-nexus-browser");

        JsonNode staffWeb = findClient(root, "staff-web");
        assertThat(staffWeb).isNotNull();
        assertThat(staffWeb.path("publicClient").asBoolean()).isTrue();
        assertThat(staffWeb.path("attributes").path("pkce.code.challenge.method").asText()).isEqualTo("S256");
        assertThat(staffWeb.path("directAccessGrantsEnabled").asBoolean()).isFalse();

        JsonNode staffMobile = findClient(root, "staff-mobile");
        assertThat(staffMobile).isNotNull();
        assertThat(staffMobile.path("publicClient").asBoolean()).isTrue();
        assertThat(staffMobile.path("attributes").path("pkce.code.challenge.method").asText()).isEqualTo("S256");
        assertThat(staffMobile.path("directAccessGrantsEnabled").asBoolean()).isFalse();

        JsonNode api = findClient(root, "venue-nexus-api");
        assertThat(api).isNotNull();
        assertThat(api.path("bearerOnly").asBoolean()).isTrue();
    }

    private static JsonNode findClient(JsonNode root, String clientId) {
        for (JsonNode client : root.path("clients")) {
            if (clientId.equals(client.path("clientId").asText())) {
                return client;
            }
        }
        return null;
    }
}
