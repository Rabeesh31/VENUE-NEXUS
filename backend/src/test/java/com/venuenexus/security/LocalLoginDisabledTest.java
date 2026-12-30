package com.venuenexus.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LocalLoginDisabledTest {

    @Test
    void profileGuardRejectsCombiningReleaseAndLocal() {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles("release", "local");
        ProfileGuard guard = new ProfileGuard(env);
        assertThatThrownBy(guard::validateProfiles)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("release/demo");
    }

    @Test
    void profileGuardAllowsReleaseAlone() {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles("release");
        new ProfileGuard(env).validateProfiles();
    }

    @Test
    void audienceValidatorChecksVenueNexusApi() {
        var validator = KeycloakJwtConfig.audienceValidator("venue-nexus-api");
        Jwt ok = Jwt.withTokenValue("t").header("alg", "RS256")
                .audience(List.of("venue-nexus-api"))
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60)).build();
        Jwt bad = Jwt.withTokenValue("t").header("alg", "RS256")
                .audience(List.of("other-client"))
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60)).build();

        assertThat(validator.validate(ok).hasErrors()).isFalse();
        assertThat(validator.validate(bad).hasErrors()).isTrue();
    }

    @Test
    void keycloakJwtDecoderBuildsLazilyWhileKeycloakIsDown() {
        KeycloakJwtConfig config = new KeycloakJwtConfig();
        var decoder = config.keycloakJwtDecoder(
                "http://127.0.0.1:59999/realms/venue-nexus", "", "venue-nexus-api");
        assertThat(decoder).isNotNull();
    }
}
