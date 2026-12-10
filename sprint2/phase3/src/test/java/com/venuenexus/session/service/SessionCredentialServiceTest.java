package com.venuenexus.session.service;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.venuenexus.common.ApiException;
import com.venuenexus.common.ErrorCode;
import com.venuenexus.session.config.SessionProperties;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SessionCredentialServiceTest {

    private static final String KEY_32 =  "a".repeat(32);
    private static final Instant NOW = Instant.parse("2026-12-08T10:00:00Z");

    @Test
    void issuesAndVerifiesValidHs256Credential() {
        SessionCredentialService service = createService(KEY_32, "standalone");
        UUID sid = UUID.randomUUID();
        UUID tid = UUID.randomUUID();
        UUID rid = UUID.randomUUID();
        Instant exp = NOW.plusSeconds(3600);

        String token = service.issue(sid, tid, rid, exp);
        SessionCredentialService.CredentialClaims claims = service.verify(token);

        assertThat(claims.sessionId()).isEqualTo(sid);
        assertThat(claims.tenantId()).isEqualTo(tid);
        assertThat(claims.resourceId()).isEqualTo(rid);
        assertThat(claims.expiresAt()).isEqualTo(exp);
    }

    @Test
    void rejectsTamperedExpiredAndWrongTypeCredentials() throws Exception {
        SessionCredentialService service = createService(KEY_32, "standalone");
        UUID sid = UUID.randomUUID();
        UUID tid = UUID.randomUUID();
        UUID rid = UUID.randomUUID();

        String valid = service.issue(sid, tid, rid, NOW.plusSeconds(300));
        String tampered = valid.substring(0, valid.length() - 2) + "XX";
        assertThatThrownBy(() -> service.verify(tampered))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.SESSION_EXPIRED);

        String expired = service.issue(sid, tid, rid, NOW.minusSeconds(10));
        assertThatThrownBy(() -> service.verify(expired))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.SESSION_EXPIRED);

        JWTClaimsSet wrongTypClaims = new JWTClaimsSet.Builder()
                .claim("sid", sid.toString())
                .claim("tid", tid.toString())
                .claim("rid", rid.toString())
                .claim("typ", "scanContext")
                .expirationTime(Date.from(NOW.plusSeconds(300)))
                .build();
        SignedJWT wrongTypJwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), wrongTypClaims);
        wrongTypJwt.sign(new MACSigner(KEY_32.getBytes(StandardCharsets.UTF_8)));

        assertThatThrownBy(() -> service.verify(wrongTypJwt.serialize()))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.SESSION_EXPIRED);
    }

    @Test
    void refusesStartupOutsideTestProfileWhenKeyMissingOrTooShort() {
        assertThatThrownBy(() -> createService("", "standalone"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32 bytes");

        assertThatThrownBy(() -> createService("too-short", "prod"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32 bytes");

        // Test profile permits fallback without failing startup
        SessionCredentialService testService = createService("", "test");
        String token = testService.issue(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), NOW.plusSeconds(60));
        assertThat(testService.verify(token)).isNotNull();
    }

    private static SessionCredentialService createService(String key, String profile) {
        SessionProperties props = new SessionProperties();
        props.setCredentialSigningKey(key);
        MockEnvironment env = new MockEnvironment().withProperty("spring.profiles.active", profile);
        env.setActiveProfiles(profile);
        SessionCredentialService svc = new SessionCredentialService(props, env, Clock.fixed(NOW, ZoneOffset.UTC));
        svc.initKey();
        return svc;
    }
}
