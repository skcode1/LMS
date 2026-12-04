package com.example.demo.security;

import com.example.demo.entity.User;
import com.example.demo.repository.UserRepository;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Enforces per-IP sliding-window rate limits (Redis atomic INCR + EXPIRE with in-memory fallback)
 * and progressive account lockout tracking backed by the users table.
 */
@Slf4j
@Service
public class LoginProtectionService {

    private static final String RATE_LIMIT_PREFIX = "lms:auth:ratelimit:";

    private final AuthSecurityProperties properties;
    private final StringRedisTemplate redisTemplate;
    private final UserRepository userRepository;
    private final SecurityAuditService auditService;
    private final ConcurrentMap<String, Deque<Instant>> fallbackWindows = new ConcurrentHashMap<>();

    public LoginProtectionService(AuthSecurityProperties properties,
                                  StringRedisTemplate redisTemplate,
                                  UserRepository userRepository,
                                  SecurityAuditService auditService) {
        this.properties = properties;
        this.redisTemplate = redisTemplate;
        this.userRepository = userRepository;
        this.auditService = auditService;
    }

    public void checkRateLimit(String action, String ipAddress, String actorEmail, String userAgent) {
        String safeIp = (ipAddress == null || ipAddress.isBlank()) ? "unknown" : ipAddress.trim();
        int maxAttempts = Math.max(1, properties.getRateLimit().getMaxAttemptsPerIp());
        int windowSeconds = Math.max(1, properties.getRateLimit().getWindowSeconds());

        String key = action + ":" + safeIp;
        try {
            String redisKey = RATE_LIMIT_PREFIX + key;
            Long count = redisTemplate.opsForValue().increment(redisKey);
            if (count != null && count == 1L) {
                redisTemplate.expire(redisKey, Duration.ofSeconds(windowSeconds));
            }
            if (count != null && count > maxAttempts) {
                Long ttlSeconds = redisTemplate.getExpire(redisKey);
                long retryAfter = (ttlSeconds != null && ttlSeconds > 0) ? ttlSeconds : windowSeconds;
                logRateLimited(action, actorEmail, safeIp, userAgent, retryAfter);
                throw new RateLimitExceededException("Too many authentication attempts. Please retry later.", retryAfter);
            }
            return;
        } catch (DataAccessException ex) {
            log.warn("Redis unavailable for auth rate limit; using in-memory sliding window fallback: {}",
                    ex.getMessage());
        }

        long retryAfter = checkFallbackRateLimit(key, maxAttempts, windowSeconds);
        if (retryAfter > 0) {
            logRateLimited(action, actorEmail, safeIp, userAgent, retryAfter);
            throw new RateLimitExceededException("Too many authentication attempts. Please retry later.", retryAfter);
        }
    }

    @Transactional
    public void checkAccountNotLocked(User user, String ipAddress, String userAgent) {
        if (user == null) {
            return;
        }
        Instant lockedUntil = user.getLockedUntil();
        if (lockedUntil == null) {
            return;
        }
        Instant now = Instant.now();
        if (lockedUntil.isAfter(now)) {
            long retryAfter = Math.max(1L, Duration.between(now, lockedUntil).getSeconds());
            auditService.record(
                    "ACCOUNT_LOCKED",
                    user.getEmail(),
                    user.getEmail(),
                    ipAddress,
                    userAgent,
                    "BLOCKED",
                    "Login attempted while account is temporarily locked"
            );
            throw new AccountLockedException(
                    "Account is temporarily locked due to repeated failed attempts", retryAfter);
        }

        // Lockout window elapsed; reset counter cleanly
        user.setLockedUntil(null);
        user.setFailedLoginAttempts(0);
        userRepository.save(user);
    }

    @Transactional(noRollbackFor = AccountLockedException.class)
    public void recordFailedLogin(String normalizedEmail, String ipAddress, String userAgent, String auditEvent) {
        User user = userRepository.findByEmail(normalizedEmail).orElse(null);
        if (user == null) {
            auditService.record(
                    auditEvent,
                    normalizedEmail,
                    normalizedEmail,
                    ipAddress,
                    userAgent,
                    "FAILURE",
                    "Invalid credentials"
            );
            return;
        }

        int nextFailures = user.getFailedLoginAttempts() + 1;
        user.setFailedLoginAttempts(nextFailures);

        int maxFailures = Math.max(1, properties.getLockout().getMaxFailedAttempts());
        if (nextFailures >= maxFailures) {
            int durationMinutes = Math.max(1, properties.getLockout().getDurationMinutes());
            Instant lockUntil = Instant.now().plus(durationMinutes, ChronoUnit.MINUTES);
            user.setLockedUntil(lockUntil);
            userRepository.save(user);

            long retryAfter = durationMinutes * 60L;
            auditService.record(
                    "ACCOUNT_LOCKED",
                    normalizedEmail,
                    normalizedEmail,
                    ipAddress,
                    userAgent,
                    "BLOCKED",
                    "Account locked for " + durationMinutes + " minutes after " + nextFailures + " failed attempts"
            );
            throw new AccountLockedException(
                    "Account locked due to too many failed attempts", retryAfter);
        }

        userRepository.save(user);
        auditService.record(
                auditEvent,
                normalizedEmail,
                normalizedEmail,
                ipAddress,
                userAgent,
                "FAILURE",
                "Attempt " + nextFailures + " of " + maxFailures
        );
    }

    @Transactional
    public void resetFailedAttempts(User user) {
        if (user == null) {
            return;
        }
        if (user.getFailedLoginAttempts() > 0 || user.getLockedUntil() != null) {
            user.setFailedLoginAttempts(0);
            user.setLockedUntil(null);
            userRepository.save(user);
        }
    }

    private long checkFallbackRateLimit(String key, int maxAttempts, int windowSeconds) {
        Instant now = Instant.now();
        Instant cutoff = now.minusSeconds(windowSeconds);
        Deque<Instant> timestamps = fallbackWindows.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (timestamps) {
            while (!timestamps.isEmpty() && timestamps.peekFirst().isBefore(cutoff)) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= maxAttempts) {
                Instant oldest = timestamps.peekFirst();
                long retryAfter = oldest != null
                        ? Math.max(1L, Duration.between(now, oldest.plusSeconds(windowSeconds)).getSeconds())
                        : windowSeconds;
                return retryAfter;
            }
            timestamps.addLast(now);
            return 0L;
        }
    }

    private void logRateLimited(String action, String actorEmail, String ipAddress, String userAgent, long retryAfter) {
        auditService.record(
                "RATE_LIMITED",
                actorEmail,
                actorEmail,
                ipAddress,
                userAgent,
                "BLOCKED",
                "Rate limit exceeded for action=" + action + " retryAfterSeconds=" + retryAfter
        );
    }

    public static class RateLimitExceededException extends RuntimeException {
        private final long retryAfterSeconds;

        public RateLimitExceededException(String message, long retryAfterSeconds) {
            super(message);
            this.retryAfterSeconds = retryAfterSeconds;
        }

        public long getRetryAfterSeconds() {
            return retryAfterSeconds;
        }
    }

    public static class AccountLockedException extends RuntimeException {
        private final long retryAfterSeconds;

        public AccountLockedException(String message, long retryAfterSeconds) {
            super(message);
            this.retryAfterSeconds = retryAfterSeconds;
        }

        public long getRetryAfterSeconds() {
            return retryAfterSeconds;
        }
    }
}
