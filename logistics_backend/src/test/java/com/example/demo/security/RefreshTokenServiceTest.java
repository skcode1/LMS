package com.example.demo.security;

import com.example.demo.entity.RefreshToken;
import com.example.demo.entity.SecurityAuditEventType;
import com.example.demo.entity.User;
import com.example.demo.repository.RefreshTokenRepository;
import com.example.demo.repository.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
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
    private RefreshTokenRepository refreshTokenRepository;
    private UserRepository userRepository;
    private SecurityAuditService auditService;
    private JwtProperties jwtProperties;
    private ObjectMapper objectMapper;
    private Map<String, RefreshToken> inMemoryDb;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        redisTemplate = mock(StringRedisTemplate.class);
        valueOps = mock(ValueOperations.class);
        setOps = mock(SetOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        when(redisTemplate.opsForSet()).thenReturn(setOps);

        inMemoryDb = new ConcurrentHashMap<>();
        AtomicLong idGen = new AtomicLong(1L);
        refreshTokenRepository = mock(RefreshTokenRepository.class);
        when(refreshTokenRepository.save(any(RefreshToken.class))).thenAnswer(inv -> {
            RefreshToken rt = inv.getArgument(0);
            if (rt.getId() == null) {
                rt.setId(idGen.getAndIncrement());
            }
            inMemoryDb.put(rt.getTokenHash(), rt);
            return rt;
        });
        when(refreshTokenRepository.findByTokenHash(anyString()))
                .thenAnswer(inv -> Optional.ofNullable(inMemoryDb.get(inv.getArgument(0))));
        when(refreshTokenRepository.findByFamilyId(anyString()))
                .thenAnswer(inv -> {
                    String fam = inv.getArgument(0);
                    List<RefreshToken> list = new ArrayList<>();
                    for (RefreshToken t : inMemoryDb.values()) {
                        if (fam.equals(t.getFamilyId())) list.add(t);
                    }
                    return list;
                });
        when(refreshTokenRepository.findByUserIdAndRevokedFalse(anyLong()))
                .thenAnswer(inv -> {
                    Long uid = inv.getArgument(0);
                    List<RefreshToken> list = new ArrayList<>();
                    for (RefreshToken t : inMemoryDb.values()) {
                        if (uid.equals(t.getUserId()) && !t.isRevoked()) list.add(t);
                    }
                    return list;
                });

        userRepository = mock(UserRepository.class);
        when(userRepository.findById(anyLong())).thenAnswer(inv -> {
            User u = new User("cust@virex.com", "pw", User.Role.CUSTOMER);
            u.setId(inv.getArgument(0));
            return Optional.of(u);
        });

        auditService = mock(SecurityAuditService.class);

        jwtProperties = new JwtProperties();
        jwtProperties.setRefreshExpirationMs(604800000L);

        objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }

    @Test
    void issueNewSessionStoresSha256HashWithTtlInRedisAndDb() {
        RefreshTokenService service = new RefreshTokenService(
                redisTemplate, objectMapper, jwtProperties, refreshTokenRepository, userRepository, auditService);
        RefreshTokenService.IssuedRefreshToken issued = service.issueNewSession(12L, "ops@virex.com");

        assertNotNull(issued.rawToken());
        assertNotEquals(issued.rawToken(), issued.tokenHash());
        assertEquals(64, issued.tokenHash().length());
        assertTrue(inMemoryDb.containsKey(issued.tokenHash()));

        ArgumentCaptor<String> keyCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> payloadCaptor = ArgumentCaptor.forClass(String.class);
        verify(valueOps).set(keyCaptor.capture(), payloadCaptor.capture(), any(Duration.class));
        assertTrue(keyCaptor.getValue().startsWith("lms:auth:refresh:"));
        assertFalse(keyCaptor.getValue().contains(issued.rawToken()));
        assertFalse(payloadCaptor.getValue().contains(issued.rawToken()));
    }

    @Test
    void rotationAndReuseDetectionWorkInDbFallbackWhenRedisIsUnavailable() {
        when(valueOps.get(anyString())).thenThrow(new RedisConnectionFailureException("Redis down"));
        doThrow(new RedisConnectionFailureException("Redis down"))
                .when(valueOps).set(anyString(), anyString(), any(Duration.class));
        when(setOps.members(anyString())).thenThrow(new RedisConnectionFailureException("Redis down"));

        RefreshTokenService service = new RefreshTokenService(
                redisTemplate, objectMapper, jwtProperties, refreshTokenRepository, userRepository, auditService);

        RefreshTokenService.IssuedRefreshToken first = service.issueNewSession(4L, "cust@virex.com");
        RefreshTokenService.RotationResult rotated = service.rotate(first.rawToken());

        assertEquals("cust@virex.com", rotated.email());
        assertNotEquals(first.rawToken(), rotated.nextToken().rawToken());
        assertEquals(first.tokenFamilyId(), rotated.nextToken().tokenFamilyId());

        assertThrows(RefreshTokenService.RefreshTokenException.class, () -> service.rotate(first.rawToken()));
        assertThrows(RefreshTokenService.RefreshTokenException.class,
                () -> service.rotate(rotated.nextToken().rawToken()));

        verify(auditService, times(2))
                .record(eq(SecurityAuditEventType.REFRESH_TOKEN_REUSE_DETECTED), any(), any(), any(), any(), any(), any(), eq("FAILURE"), anyString(), anyString());
    }

    @Test
    void revokeTokenInvalidatesSession() {
        when(valueOps.get(anyString())).thenThrow(new RedisConnectionFailureException("Redis down"));
        doThrow(new RedisConnectionFailureException("Redis down"))
                .when(valueOps).set(anyString(), anyString(), any(Duration.class));

        RefreshTokenService service = new RefreshTokenService(
                redisTemplate, objectMapper, jwtProperties, refreshTokenRepository, userRepository, auditService);
        RefreshTokenService.IssuedRefreshToken issued = service.issueNewSession(8L, "admin@virex.com");

        service.revokeToken(issued.rawToken());
        assertThrows(RefreshTokenService.RefreshTokenException.class, () -> service.rotate(issued.rawToken()));
    }
}
