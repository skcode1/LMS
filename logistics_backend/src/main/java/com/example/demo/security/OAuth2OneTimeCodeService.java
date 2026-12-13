package com.example.demo.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * Single-use, short-lived opaque exchange code store for Google OAuth2 callback redirects
 * so raw JWT access tokens are never exposed in browser redirect URLs.
 */
@Slf4j
@Service
public class OAuth2OneTimeCodeService {

    private static final String REDIS_PREFIX = "lms:oauth:code:";
    private static final Duration CODE_TTL = Duration.ofSeconds(60);
    private static final int MAX_FALLBACK_ENTRIES = 10_000;

    private final SecureRandom secureRandom = new SecureRandom();
    private final ConcurrentMap<String, StoredCode> fallbackStore = new ConcurrentHashMap<>();
    private StringRedisTemplate redisTemplate;

    @Autowired(required = false)
    public void setRedisTemplate(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    public String issueCode(Long userId) {
        if (userId == null) {
            throw new IllegalArgumentException("User id is required to issue an OAuth2 exchange code");
        }
        byte[] randomBytes = new byte[32];
        secureRandom.nextBytes(randomBytes);
        String rawCode = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
        String codeHash = sha256Hex(rawCode);

        if (redisTemplate != null) {
            try {
                redisTemplate.opsForValue().set(REDIS_PREFIX + codeHash, String.valueOf(userId), CODE_TTL);
                return rawCode;
            } catch (DataAccessException ex) {
                log.warn("Redis unavailable storing OAuth2 exchange code; using bounded fallback: {}", ex.getMessage());
            }
        }
        pruneFallbackIfNeeded();
        fallbackStore.put(codeHash, new StoredCode(userId, Instant.now().plus(CODE_TTL)));
        return rawCode;
    }

    public Long consumeCode(String rawCode) {
        if (rawCode == null || rawCode.isBlank()) {
            return null;
        }
        String codeHash = sha256Hex(rawCode.trim());
        if (redisTemplate != null) {
            try {
                String value = redisTemplate.opsForValue().getAndDelete(REDIS_PREFIX + codeHash);
                if (value != null && !value.isBlank()) {
                    return Long.parseLong(value);
                }
            } catch (DataAccessException ex) {
                log.warn("Redis unavailable consuming OAuth2 exchange code; checking fallback: {}", ex.getMessage());
            }
        }
        StoredCode entry = fallbackStore.remove(codeHash);
        if (entry != null && entry.expiresAt().isAfter(Instant.now())) {
            return entry.userId();
        }
        return null;
    }

    private void pruneFallbackIfNeeded() {
        if (fallbackStore.size() < MAX_FALLBACK_ENTRIES) {
            return;
        }
        Instant now = Instant.now();
        for (Map.Entry<String, StoredCode> entry : fallbackStore.entrySet()) {
            if (!entry.getValue().expiresAt().isAfter(now)) {
                fallbackStore.remove(entry.getKey());
            }
        }
        if (fallbackStore.size() >= MAX_FALLBACK_ENTRIES) {
            fallbackStore.clear();
        }
    }

    private static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private record StoredCode(Long userId, Instant expiresAt) {
    }
}
