package com.example.demo.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.SetOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class RefreshTokenServiceTest {

    private StringRedisTemplate redisTemplate;
    private ValueOperations<String, String> valueOps;
    private SetOperations<String, String> setOps;
    private JwtProperties jwtProperties;
    private ObjectMapper objectMapper;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        redisTemplate = mock(StringRedisTemplate.class);
        valueOps = mock(ValueOperations.class);
        setOps = mock(SetOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        when(redisTemplate.opsForSet()).thenReturn(setOps);

        jwtProperties = new JwtProperties();
        jwtProperties.setRefreshExpirationMs(604800000L);

        objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }

    @Test
    void issueNewSessionStoresSha256HashWithTtlInRedis() {
        RefreshTokenService service = new RefreshTokenService(redisTemplate, objectMapper, jwtProperties);
        RefreshTokenService.IssuedRefreshToken issued = service.issueNewSession(12L, "ops@virex.com");

        assertNotNull(issued.rawToken());
        assertNotEquals(issued.rawToken(), issued.tokenHash());
        assertEquals(64, issued.tokenHash().length());

        ArgumentCaptor<String> keyCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> payloadCaptor = ArgumentCaptor.forClass(String.class);
        verify(valueOps).set(keyCaptor.capture(), payloadCaptor.capture(), any(Duration.class));
        assertTrue(keyCaptor.getValue().startsWith("lms:auth:refresh:"));
        assertFalse(keyCaptor.getValue().contains(issued.rawToken()));
        assertFalse(payloadCaptor.getValue().contains(issued.rawToken()));
    }

    @Test
    void rotationAndReuseDetectionWorkInFallbackWhenRedisIsUnavailable() {
        when(valueOps.get(anyString())).thenThrow(new RedisConnectionFailureException("Redis down"));
        doThrow(new RedisConnectionFailureException("Redis down")).when(valueOps).set(anyString(), anyString(), any(Duration.class));
        when(setOps.members(anyString())).thenThrow(new RedisConnectionFailureException("Redis down"));

        RefreshTokenService service = new RefreshTokenService(redisTemplate, objectMapper, jwtProperties);

        RefreshTokenService.IssuedRefreshToken first = service.issueNewSession(4L, "cust@virex.com");
        RefreshTokenService.RotationResult rotated = service.rotate(first.rawToken());

        assertEquals("cust@virex.com", rotated.email());
        assertNotEquals(first.rawToken(), rotated.nextToken().rawToken());
        assertEquals(first.tokenFamilyId(), rotated.nextToken().tokenFamilyId());

        // Replaying the already-rotated first token must trigger family revocation
        assertThrows(RefreshTokenService.RefreshTokenException.class, () -> service.rotate(first.rawToken()));

        // The second token in the same family must now also be revoked
        assertThrows(RefreshTokenService.RefreshTokenException.class,
                () -> service.rotate(rotated.nextToken().rawToken()));
    }

    @Test
    void revokeTokenInvalidatesSessionInFallbackStore() {
        when(valueOps.get(anyString())).thenThrow(new RedisConnectionFailureException("Redis down"));
        doThrow(new RedisConnectionFailureException("Redis down")).when(valueOps).set(anyString(), anyString(), any(Duration.class));

        RefreshTokenService service = new RefreshTokenService(redisTemplate, objectMapper, jwtProperties);
        RefreshTokenService.IssuedRefreshToken issued = service.issueNewSession(8L, "admin@virex.com");

        service.revokeToken(issued.rawToken());
        assertThrows(RefreshTokenService.RefreshTokenException.class, () -> service.rotate(issued.rawToken()));
    }
}
