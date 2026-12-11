package com.example.demo.security;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TokenRevocationServiceTest {

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    @Test
    void failsClosedOnIsRevokedWhenRedisIsUnavailable() {
        when(redisTemplate.hasKey(anyString()))
                .thenThrow(new QueryTimeoutException("Redis TLS handshake timeout"));
        TokenRevocationService service = new TokenRevocationService(redisTemplate, true);

        assertThatThrownBy(() -> service.isRevoked("jti-123"))
                .isInstanceOf(RevocationStoreUnavailableException.class)
                .hasMessageContaining("failing closed");
    }

    @Test
    void failsClosedOnRevokeJtiWhenRedisIsUnavailable() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        doThrow(new QueryTimeoutException("Redis connection refused"))
                .when(valueOperations).set(anyString(), anyString(), any());
        TokenRevocationService service = new TokenRevocationService(redisTemplate, true);

        assertThatThrownBy(() -> service.revokeJti("jti-456", Instant.now().plusSeconds(300)))
                .isInstanceOf(RevocationStoreUnavailableException.class)
                .hasMessageContaining("Unable to record token revocation");
    }

    @Test
    void failOpenModeAllowsLocalFallbackWhenExplicitlyConfiguredForTests() {
        when(redisTemplate.hasKey(anyString()))
                .thenThrow(new QueryTimeoutException("Redis offline in test"));
        TokenRevocationService service = new TokenRevocationService(redisTemplate, false);

        assertThat(service.isRevoked("unknown-jti")).isFalse();
    }
}
