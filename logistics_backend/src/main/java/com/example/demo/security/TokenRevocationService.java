package com.example.demo.security;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * Tracks revoked access JWT identifiers (jti) until their natural expiry
 * using Redis SETEX with an automatic in-memory fallback when Redis is offline.
 */
@Slf4j
@Service
public class TokenRevocationService {

    private static final String REVOKED_JTI_PREFIX = "lms:auth:revoked:jti:";

    private final StringRedisTemplate redisTemplate;
    private final ConcurrentMap<String, Instant> fallbackRevokedJtis = new ConcurrentHashMap<>();

    public TokenRevocationService(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    public void revokeJti(String jti, Instant expiresAt) {
        if (jti == null || jti.isBlank()) {
            return;
        }
        Instant effectiveExpiry = expiresAt != null ? expiresAt : Instant.now().plusSeconds(900);
        Duration ttl = Duration.between(Instant.now(), effectiveExpiry);
        if (ttl.isZero() || ttl.isNegative()) {
            return;
        }

        pruneExpired();
        fallbackRevokedJtis.put(jti, effectiveExpiry);

        try {
            redisTemplate.opsForValue().set(REVOKED_JTI_PREFIX + jti, "1", ttl);
        } catch (DataAccessException ex) {
            log.warn("Redis unavailable storing revoked jti; recorded in fallback store: {}", ex.getMessage());
        }
    }

    public boolean isRevoked(String jti) {
        if (jti == null || jti.isBlank()) {
            return false;
        }
        pruneExpired();
        Instant localExpiry = fallbackRevokedJtis.get(jti);
        if (localExpiry != null && localExpiry.isAfter(Instant.now())) {
            return true;
        }
        try {
            return Boolean.TRUE.equals(redisTemplate.hasKey(REVOKED_JTI_PREFIX + jti));
        } catch (DataAccessException ex) {
            log.warn("Redis unavailable checking revoked jti; using fallback result only: {}", ex.getMessage());
            return false;
        }
    }

    private void pruneExpired() {
        if (fallbackRevokedJtis.size() < 2000) {
            return;
        }
        Instant now = Instant.now();
        for (Map.Entry<String, Instant> entry : fallbackRevokedJtis.entrySet()) {
            if (!entry.getValue().isAfter(now)) {
                fallbackRevokedJtis.remove(entry.getKey());
            }
        }
    }
}
