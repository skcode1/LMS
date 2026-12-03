package com.example.demo.security;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * Manages cryptographically random, single-use rotating refresh tokens.
 * Tokens are stored hashed with SHA-256 at rest in Redis (with TTL matching refresh lifetime)
 * and backed by an in-memory fallback store when Redis is unavailable.
 */
@Slf4j
@Service
public class RefreshTokenService {

    private static final String TOKEN_KEY_PREFIX = "lms:auth:refresh:";
    private static final String FAMILY_KEY_PREFIX = "lms:auth:refresh:family:";
    private static final int TOKEN_BYTE_LENGTH = 48;

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final JwtProperties jwtProperties;
    private final SecureRandom secureRandom = new SecureRandom();

    private final ConcurrentMap<String, RefreshTokenEntry> fallbackTokenStore = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, Set<String>> fallbackFamilyIndex = new ConcurrentHashMap<>();

    public RefreshTokenService(StringRedisTemplate redisTemplate,
                               ObjectMapper objectMapper,
                               JwtProperties jwtProperties) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.jwtProperties = jwtProperties;
    }

    public IssuedRefreshToken issueNewSession(Long userId, String email) {
        String familyId = UUID.randomUUID().toString();
        return createAndStoreToken(userId, email, familyId);
    }

    public RotationResult rotate(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw new RefreshTokenException("Missing refresh token");
        }

        String tokenHash = sha256Hex(rawRefreshToken);
        RefreshTokenEntry existing = loadEntry(tokenHash);
        if (existing == null) {
            throw new RefreshTokenException("Invalid or expired refresh token");
        }

        if (existing.isRevoked()) {
            log.warn("Security audit: refresh token reuse detected for user={} familyId={}; revoking family",
                    existing.getEmail(), existing.getTokenFamilyId());
            revokeFamily(existing.getTokenFamilyId());
            throw new RefreshTokenException("Refresh token reuse detected; session family revoked");
        }

        if (existing.getExpiresAt() == null || Instant.now().isAfter(existing.getExpiresAt())) {
            markTokenRevoked(existing);
            throw new RefreshTokenException("Refresh token expired");
        }

        markTokenRevoked(existing);
        IssuedRefreshToken next = createAndStoreToken(existing.getUserId(), existing.getEmail(), existing.getTokenFamilyId());
        return new RotationResult(existing.getUserId(), existing.getEmail(), next);
    }

    public void revokeToken(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            return;
        }
        String tokenHash = sha256Hex(rawRefreshToken);
        RefreshTokenEntry entry = loadEntry(tokenHash);
        if (entry != null) {
            revokeFamily(entry.getTokenFamilyId());
        }
    }

    public void revokeFamily(String familyId) {
        if (familyId == null || familyId.isBlank()) {
            return;
        }

        // Revoke in fallback store unconditionally so local state stays synchronized
        Set<String> localHashes = fallbackFamilyIndex.get(familyId);
        if (localHashes != null) {
            for (String hash : localHashes) {
                RefreshTokenEntry entry = fallbackTokenStore.get(hash);
                if (entry != null) {
                    entry.setRevoked(true);
                }
            }
        }

        try {
            Set<String> redisHashes = redisTemplate.opsForSet().members(FAMILY_KEY_PREFIX + familyId);
            if (redisHashes != null) {
                for (String hash : redisHashes) {
                    RefreshTokenEntry entry = loadFromRedis(hash);
                    if (entry != null && !entry.isRevoked()) {
                        entry.setRevoked(true);
                        saveToRedis(hash, entry);
                    }
                }
            }
        } catch (DataAccessException ex) {
            log.warn("Redis unavailable during refresh family revocation; revoked fallback store only: {}",
                    ex.getMessage());
        }
    }

    private IssuedRefreshToken createAndStoreToken(Long userId, String email, String familyId) {
        byte[] randomBytes = new byte[TOKEN_BYTE_LENGTH];
        secureRandom.nextBytes(randomBytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
        String tokenHash = sha256Hex(rawToken);
        long ttlMs = jwtProperties.getRefreshExpirationMs();
        Instant expiresAt = Instant.now().plusMillis(ttlMs);

        RefreshTokenEntry entry = new RefreshTokenEntry();
        entry.setTokenHash(tokenHash);
        entry.setUserId(userId);
        entry.setEmail(email);
        entry.setTokenFamilyId(familyId);
        entry.setExpiresAt(expiresAt);
        entry.setRevoked(false);

        persistEntry(entry);
        return new IssuedRefreshToken(rawToken, tokenHash, familyId, expiresAt);
    }

    private void persistEntry(RefreshTokenEntry entry) {
        saveToFallback(entry);
        try {
            saveToRedis(entry.getTokenHash(), entry);
            String familyKey = FAMILY_KEY_PREFIX + entry.getTokenFamilyId();
            redisTemplate.opsForSet().add(familyKey, entry.getTokenHash());
            redisTemplate.expire(familyKey, Duration.ofMillis(jwtProperties.getRefreshExpirationMs()));
        } catch (DataAccessException ex) {
            log.warn("Redis unavailable storing refresh token; using in-memory fallback: {}", ex.getMessage());
        }
    }

    private RefreshTokenEntry loadEntry(String tokenHash) {
        try {
            RefreshTokenEntry redisEntry = loadFromRedis(tokenHash);
            if (redisEntry != null) {
                return redisEntry;
            }
        } catch (DataAccessException ex) {
            log.warn("Redis unavailable reading refresh token; checking in-memory fallback: {}", ex.getMessage());
        }
        return loadFromFallback(tokenHash);
    }

    private void markTokenRevoked(RefreshTokenEntry entry) {
        entry.setRevoked(true);
        saveToFallback(entry);
        try {
            saveToRedis(entry.getTokenHash(), entry);
        } catch (DataAccessException ex) {
            log.warn("Redis unavailable marking refresh token revoked; updated fallback store: {}", ex.getMessage());
        }
    }

    private void saveToRedis(String tokenHash, RefreshTokenEntry entry) {
        Duration remaining = remainingTtl(entry.getExpiresAt());
        if (remaining.isZero() || remaining.isNegative()) {
            remaining = Duration.ofSeconds(60);
        }
        try {
            String json = objectMapper.writeValueAsString(entry);
            redisTemplate.opsForValue().set(TOKEN_KEY_PREFIX + tokenHash, json, remaining);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize refresh token entry", ex);
        }
    }

    private RefreshTokenEntry loadFromRedis(String tokenHash) {
        String json = redisTemplate.opsForValue().get(TOKEN_KEY_PREFIX + tokenHash);
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, RefreshTokenEntry.class);
        } catch (JsonProcessingException ex) {
            log.warn("Corrupt refresh token entry in Redis for hash prefix={}",
                    tokenHash.substring(0, Math.min(8, tokenHash.length())));
            return null;
        }
    }

    private void saveToFallback(RefreshTokenEntry entry) {
        pruneExpiredFallbackEntries();
        fallbackTokenStore.put(entry.getTokenHash(), entry);
        fallbackFamilyIndex
                .computeIfAbsent(entry.getTokenFamilyId(), k -> ConcurrentHashMap.newKeySet())
                .add(entry.getTokenHash());
    }

    private RefreshTokenEntry loadFromFallback(String tokenHash) {
        pruneExpiredFallbackEntries();
        return fallbackTokenStore.get(tokenHash);
    }

    private void pruneExpiredFallbackEntries() {
        if (fallbackTokenStore.size() < 1000) {
            return;
        }
        Instant cutoff = Instant.now().minusSeconds(60);
        for (Map.Entry<String, RefreshTokenEntry> item : fallbackTokenStore.entrySet()) {
            Instant exp = item.getValue().getExpiresAt();
            if (exp != null && exp.isBefore(cutoff)) {
                fallbackTokenStore.remove(item.getKey());
            }
        }
    }

    private Duration remainingTtl(Instant expiresAt) {
        if (expiresAt == null) {
            return Duration.ofMillis(jwtProperties.getRefreshExpirationMs());
        }
        return Duration.between(Instant.now(), expiresAt);
    }

    static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
        }
    }

    public static class RefreshTokenEntry {
        private String tokenHash;
        private Long userId;
        private String email;
        private String tokenFamilyId;
        private Instant expiresAt;
        private boolean revoked;

        public String getTokenHash() {
            return tokenHash;
        }

        public void setTokenHash(String tokenHash) {
            this.tokenHash = tokenHash;
        }

        public Long getUserId() {
            return userId;
        }

        public void setUserId(Long userId) {
            this.userId = userId;
        }

        public String getEmail() {
            return email;
        }

        public void setEmail(String email) {
            this.email = email;
        }

        public String getTokenFamilyId() {
            return tokenFamilyId;
        }

        public void setTokenFamilyId(String tokenFamilyId) {
            this.tokenFamilyId = tokenFamilyId;
        }

        public Instant getExpiresAt() {
            return expiresAt;
        }

        public void setExpiresAt(Instant expiresAt) {
            this.expiresAt = expiresAt;
        }

        public boolean isRevoked() {
            return revoked;
        }

        public void setRevoked(boolean revoked) {
            this.revoked = revoked;
        }
    }

    public record IssuedRefreshToken(String rawToken, String tokenHash, String tokenFamilyId, Instant expiresAt) {
    }

    public record RotationResult(Long userId, String email, IssuedRefreshToken nextToken) {
    }

    public static class RefreshTokenException extends RuntimeException {
        public RefreshTokenException(String message) {
            super(message);
        }
    }
}
