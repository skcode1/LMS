package com.example.demo.security;

import com.example.demo.entity.RefreshToken;
import com.example.demo.entity.SecurityAuditEventType;
import com.example.demo.entity.User;
import com.example.demo.repository.RefreshTokenRepository;
import com.example.demo.repository.UserRepository;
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
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages cryptographically random 256-bit single-use rotating refresh tokens.
 * Tokens are stored hashed (SHA-256) in the durable `refresh_tokens` table and cached
 * in Redis with TTL matching refresh lifetime; token reuse revokes the entire token family,
 * increments the user's tokenVersion, and invalidates all active user sessions immediately.
 */
@Slf4j
@Service
public class RefreshTokenService {

    private static final String TOKEN_KEY_PREFIX = "lms:auth:refresh:";
    private static final String FAMILY_KEY_PREFIX = "lms:auth:refresh:family:";
    private static final int TOKEN_BYTE_LENGTH = 32;

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final JwtProperties jwtProperties;
    private final RefreshTokenRepository refreshTokenRepository;
    private final UserRepository userRepository;
    private final SecurityAuditService auditService;
    private final SecureRandom secureRandom = new SecureRandom();

    public RefreshTokenService(StringRedisTemplate redisTemplate,
                               ObjectMapper objectMapper,
                               JwtProperties jwtProperties,
                               RefreshTokenRepository refreshTokenRepository,
                               UserRepository userRepository,
                               SecurityAuditService auditService) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.jwtProperties = jwtProperties;
        this.refreshTokenRepository = refreshTokenRepository;
        this.userRepository = userRepository;
        this.auditService = auditService;
    }

    @Transactional
    public IssuedRefreshToken issueNewSession(Long userId, String email) {
        return issueNewSession(userId, email, null, null);
    }

    @Transactional
    public IssuedRefreshToken issueNewSession(Long userId, String email, String ipAddress, String userAgent) {
        String familyId = UUID.randomUUID().toString();
        return createAndStoreToken(userId, email, familyId, ipAddress, userAgent);
    }

    @Transactional(noRollbackFor = RefreshTokenException.class)
    public RotationResult rotate(String rawRefreshToken) {
        return rotate(rawRefreshToken, null, null);
    }

    @Transactional(noRollbackFor = RefreshTokenException.class)
    public RotationResult rotate(String rawRefreshToken, String ipAddress, String userAgent) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw new RefreshTokenException("Missing refresh token");
        }

        String tokenHash = sha256Hex(rawRefreshToken);
        RefreshToken existing = loadToken(tokenHash);
        if (existing == null) {
            throw new RefreshTokenException("Invalid or expired refresh token");
        }

        String userEmail = resolveEmail(existing.getUserId());

        if (existing.isRevoked()) {
            log.warn("Security audit: refresh token reuse detected for user={} familyId={}; revoking all sessions",
                    userEmail, existing.getFamilyId());
            revokeFamily(existing.getFamilyId());
            revokeAllForUser(existing.getUserId());
            userRepository.findById(existing.getUserId()).ifPresent(user -> {
                user.incrementTokenVersion();
                userRepository.save(user);
            });
            auditService.record(
                    SecurityAuditEventType.REFRESH_TOKEN_REUSE_DETECTED,
                    userEmail,
                    userEmail,
                    null,
                    null,
                    ipAddress,
                    userAgent,
                    "FAILURE",
                    "Rotated or revoked refresh token replayed",
                    "Rotated/revoked refresh token replayed; family=" + existing.getFamilyId()
            );
            throw new RefreshTokenException("Refresh token reuse detected; session family revoked");
        }

        if (existing.getExpiresAt() == null || Instant.now().isAfter(existing.getExpiresAt())) {
            existing.setRevoked(true);
            persistTokenUpdate(existing, userEmail);
            throw new RefreshTokenException("Refresh token expired");
        }

        IssuedRefreshToken next = createAndStoreToken(
                existing.getUserId(), userEmail, existing.getFamilyId(), ipAddress, userAgent);
        existing.setRevoked(true);
        existing.setReplacedByHash(next.tokenHash());
        persistTokenUpdate(existing, userEmail);

        auditService.record(
                SecurityAuditEventType.REFRESH_TOKEN_ROTATED,
                userEmail,
                userEmail,
                ipAddress,
                userAgent,
                "SUCCESS",
                "Refresh token rotated in family=" + existing.getFamilyId()
        );
        return new RotationResult(existing.getUserId(), userEmail, next);
    }

    @Transactional
    public void revokeToken(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            return;
        }
        String tokenHash = sha256Hex(rawRefreshToken);
        RefreshToken entry = loadToken(tokenHash);
        if (entry != null) {
            revokeFamily(entry.getFamilyId());
        }
    }

    @Transactional
    public void revokeFamily(String familyId) {
        if (familyId == null || familyId.isBlank()) {
            return;
        }
        List<RefreshToken> familyTokens = refreshTokenRepository.findByFamilyId(familyId);
        for (RefreshToken token : familyTokens) {
            if (!token.isRevoked()) {
                token.setRevoked(true);
                refreshTokenRepository.save(token);
                syncRevokedToRedis(token);
            }
        }

        try {
            Set<String> redisHashes = redisTemplate.opsForSet().members(FAMILY_KEY_PREFIX + familyId);
            if (redisHashes != null) {
                for (String hash : redisHashes) {
                    RefreshTokenCache cached = loadFromRedis(hash);
                    if (cached != null && !cached.isRevoked()) {
                        cached.setRevoked(true);
                        saveToRedis(hash, cached);
                    }
                }
            }
        } catch (DataAccessException ex) {
            log.warn("Redis unavailable during refresh family revocation; revoked in DB: {}", ex.getMessage());
        }
    }

    @Transactional
    public void revokeAllForUser(Long userId) {
        if (userId == null) {
            return;
        }
        List<RefreshToken> activeTokens = refreshTokenRepository.findByUserIdAndRevokedFalse(userId);
        for (RefreshToken token : activeTokens) {
            token.setRevoked(true);
            refreshTokenRepository.save(token);
            syncRevokedToRedis(token);
        }
    }

    private IssuedRefreshToken createAndStoreToken(Long userId,
                                                   String email,
                                                   String familyId,
                                                   String ipAddress,
                                                   String userAgent) {
        byte[] randomBytes = new byte[TOKEN_BYTE_LENGTH];
        secureRandom.nextBytes(randomBytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
        String tokenHash = sha256Hex(rawToken);
        long ttlMs = jwtProperties.getRefreshExpirationMs();
        Instant expiresAt = Instant.now().plusMillis(ttlMs);

        RefreshToken entity = new RefreshToken();
        entity.setTokenHash(tokenHash);
        entity.setFamilyId(familyId);
        entity.setUserId(userId);
        entity.setExpiresAt(expiresAt);
        entity.setRevoked(false);
        entity.setCreatedIp(truncate(ipAddress, 64));
        entity.setUserAgent(truncate(userAgent, 255));
        entity.setCreatedAt(Instant.now());
        refreshTokenRepository.save(entity);

        persistToRedis(entity, email);
        return new IssuedRefreshToken(rawToken, tokenHash, familyId, expiresAt);
    }

    private RefreshToken loadToken(String tokenHash) {
        RefreshToken dbToken = refreshTokenRepository.findByTokenHashForUpdate(tokenHash)
                .or(() -> refreshTokenRepository.findByTokenHash(tokenHash))
                .orElse(null);
        if (dbToken != null) {
            return dbToken;
        }
        try {
            RefreshTokenCache cached = loadFromRedis(tokenHash);
            if (cached != null) {
                RefreshToken reconstructed = new RefreshToken();
                reconstructed.setTokenHash(cached.getTokenHash());
                reconstructed.setFamilyId(cached.getTokenFamilyId());
                reconstructed.setUserId(cached.getUserId());
                reconstructed.setExpiresAt(cached.getExpiresAt());
                reconstructed.setRevoked(cached.isRevoked());
                return reconstructed;
            }
        } catch (DataAccessException ex) {
            log.warn("Redis unavailable reading refresh token; DB lookup returned empty: {}", ex.getMessage());
        }
        return null;
    }

    private void persistTokenUpdate(RefreshToken entity, String email) {
        if (entity.getId() != null || refreshTokenRepository.findByTokenHash(entity.getTokenHash()).isPresent()) {
            refreshTokenRepository.save(entity);
        }
        persistToRedis(entity, email);
    }

    private void persistToRedis(RefreshToken entity, String email) {
        RefreshTokenCache cache = new RefreshTokenCache();
        cache.setTokenHash(entity.getTokenHash());
        cache.setUserId(entity.getUserId());
        cache.setEmail(email);
        cache.setTokenFamilyId(entity.getFamilyId());
        cache.setExpiresAt(entity.getExpiresAt());
        cache.setRevoked(entity.isRevoked());

        try {
            saveToRedis(entity.getTokenHash(), cache);
            String familyKey = FAMILY_KEY_PREFIX + entity.getFamilyId();
            redisTemplate.opsForSet().add(familyKey, entity.getTokenHash());
            redisTemplate.expire(familyKey, Duration.ofMillis(jwtProperties.getRefreshExpirationMs()));
        } catch (DataAccessException ex) {
            log.warn("Redis unavailable persisting refresh token; backed by DB: {}", ex.getMessage());
        }
    }

    private void syncRevokedToRedis(RefreshToken token) {
        try {
            RefreshTokenCache cached = loadFromRedis(token.getTokenHash());
            if (cached == null) {
                cached = new RefreshTokenCache();
                cached.setTokenHash(token.getTokenHash());
                cached.setUserId(token.getUserId());
                cached.setTokenFamilyId(token.getFamilyId());
                cached.setExpiresAt(token.getExpiresAt());
            }
            cached.setRevoked(true);
            saveToRedis(token.getTokenHash(), cached);
        } catch (DataAccessException ex) {
            log.warn("Redis unavailable syncing revoked refresh token: {}", ex.getMessage());
        }
    }

    private void saveToRedis(String tokenHash, RefreshTokenCache cache) {
        long ttlMs = cache.getExpiresAt() != null
                ? Duration.between(Instant.now(), cache.getExpiresAt()).toMillis()
                : jwtProperties.getRefreshExpirationMs();
        if (ttlMs <= 0) {
            return;
        }
        try {
            redisTemplate.opsForValue().set(
                    TOKEN_KEY_PREFIX + tokenHash,
                    objectMapper.writeValueAsString(cache),
                    Duration.ofMillis(ttlMs));
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize refresh token cache entry", ex);
        }
    }

    private RefreshTokenCache loadFromRedis(String tokenHash) {
        String raw = redisTemplate.opsForValue().get(TOKEN_KEY_PREFIX + tokenHash);
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(raw, RefreshTokenCache.class);
        } catch (JsonProcessingException ex) {
            return null;
        }
    }

    private String resolveEmail(Long userId) {
        return userRepository.findById(userId)
                .map(User::getEmail)
                .orElse("user#" + userId);
    }

    public static String sha256Hex(String rawToken) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashBytes = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashBytes);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
        }
    }

    private String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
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

    public static class RefreshTokenCache {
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
}
