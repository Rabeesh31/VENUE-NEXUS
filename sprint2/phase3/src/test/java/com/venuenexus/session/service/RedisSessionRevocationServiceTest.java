package com.venuenexus.session.service;

import com.venuenexus.session.config.SessionProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RedisSessionRevocationServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-08T10:00:00Z");

    @Mock
    private StringRedisTemplate redisTemplate;
    @Mock
    private ValueOperations<String, String> valueOps;

    private RedisSessionRevocationService service;

    @BeforeEach
    void setUp() {
        SessionProperties props = new SessionProperties();
        props.setActivityThrottleSeconds(30);
        service = new RedisSessionRevocationService(redisTemplate, props, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void revokeStoresKeyWithRemainingCredentialLifetime() {
        UUID sid = UUID.randomUUID();
        when(redisTemplate.opsForValue()).thenReturn(valueOps);

        service.revoke(sid, NOW.plusSeconds(1200));

        verify(valueOps).set(RedisKeys.revokedSession(sid), "1", Duration.ofSeconds(1200));
    }

    @Test
    void revokeSkipsAlreadyExpiredCredential() {
        UUID sid = UUID.randomUUID();
        service.revoke(sid, NOW.minusSeconds(5));
        verify(redisTemplate, never()).opsForValue();
    }

    @Test
    void isRevokedAndTryAcquireActivityTouchUseExpectedRedisKeys() {
        UUID sid = UUID.randomUUID();
        when(redisTemplate.hasKey(RedisKeys.revokedSession(sid))).thenReturn(true);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        when(valueOps.setIfAbsent(RedisKeys.activityTouch(sid), "1", Duration.ofSeconds(30))).thenReturn(true);

        assertThat(RedisKeys.revokedSession(sid)).isEqualTo("nexus:s2:session:revoked:" + sid);
        assertThat(RedisKeys.activityTouch(sid)).isEqualTo("nexus:s2:session:activity:" + sid);
        assertThat(service.isRevoked(sid)).isTrue();
        assertThat(service.tryAcquireActivityTouch(sid)).isTrue();
    }
}
