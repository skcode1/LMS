package com.example.demo.security;

import com.example.demo.entity.SecurityAuditEventType;
import com.example.demo.entity.User;
import com.example.demo.repository.UserRepository;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Enforces per-IP and per-normalized-email sliding-window rate limits (Redis atomic INCR + EXPIRE
 * with an in-memory fallback) and progressive account lockout tracking backed by the users table.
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
    private MeterRegistry meterRegistry;

    public LoginProtectionService(AuthSecurityProperties properties,
                                  StringRedisTemplate redisTemplate,
                                  UserRepository userRepository,
                                  SecurityAuditService auditService) {
        this.properties = properties;
        this.redisTemplate = redisTemplate;
        this.userRepository = userRepository;
        this.auditService = auditService;
    }

    @Autowired(required = false)
    public void setMeterRegistry(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    public void checkRateLimit(String action, String ipAddress, String actorEmail, String userAgent) {
        String safeIp = (ipAddress == null || ipAddress.isBlank()) ? "unknown" : ipAddress.trim();
        int maxPerIp = Math.max(1, properties.getRateLimit().getMaxAttemptsPerIp());
        int windowSeconds = Math.max(1, properties.getRateLimit().getWindowSeconds());

        long ipRetryAfter = incrementAndCheckWindow(action + ":ip:" + safeIp, maxPerIp, windowSeconds);
        if (ipRetryAfter > 0) {
            logRateLimited(action, actorEmail, safeIp, userAgent, ipRetryAfter, "IP limit exceeded");
            throw new RateLimitExceededException(
                    "Too many authentication attempts. Please retry later.", ipRetryAfter);
        }

        if (actorEmail != null && !actorEmail.isBlank()) {
            String normalizedEmail = actorEmail.trim().toLowerCase(Locale.ROOT);
            int maxPerEmail = Math.max(1, properties.getRateLimit().getMaxAttemptsPerEmail());
            long emailRetryAfter = incrementAndCheckWindow(
                    action + ":email:" + normalizedEmail, maxPerEmail, windowSeconds);
            if (emailRetryAfter > 0) {
                logRateLimited(action, normalizedEmail, safeIp, userAgent, emailRetryAfter,
                        "Account email rate limit exceeded");
                throw new RateLimitExceededException(
                        "Too many authentication attempts for this account. Please retry later.", emailRetryAfter);
            }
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
                    SecurityAuditEventType.ACCOUNT_LOCKED,
                    user.getEmail(),
                    user.getEmail(),
                    user.getRole().name(),
                    null,
                    ipAddress,
                    userAgent,
                    "FAILURE",
                    "Account locked until " + lockedUntil,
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
        SecurityAuditEventType eventType = resolveAuditEventType(auditEvent, SecurityAuditEventType.LOGIN_FAILED);
        User user = userRepository.findByEmail(normalizedEmail).orElse(null);
        if (user == null) {
            auditService.record(
                    eventType,
                    normalizedEmail,
                    normalizedEmail,
                    null,
                    null,
                    ipAddress,
                    userAgent,
                    "FAILURE",
                    "Invalid credentials",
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
                    SecurityAuditEventType.ACCOUNT_LOCKED,
                    normalizedEmail,
                    normalizedEmail,
                    user.getRole().name(),
                    null,
                    ipAddress,
                    userAgent,
                    "FAILURE",
                    "Exceeded max failed login attempts (" + nextFailures + "/" + maxFailures + ")",
                    "Account locked for " + durationMinutes + " minutes after " + nextFailures + " failed attempts"
            );
            throw new AccountLockedException(
                    "Account locked due to too many failed attempts", retryAfter);
        }

        userRepository.save(user);
        auditService.record(
                eventType,
                normalizedEmail,
                normalizedEmail,
                user.getRole().name(),
                null,
                ipAddress,
                userAgent,
                "FAILURE",
                "Authentication failure (" + nextFailures + "/" + maxFailures + ")",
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

    @Transactional
    public void unlockAccount(User targetUser, String adminActor, String ipAddress, String userAgent) {
        if (targetUser == null) {
            return;
        }
        targetUser.setFailedLoginAttempts(0);
        targetUser.setLockedUntil(null);
        userRepository.save(targetUser);

        auditService.record(
                SecurityAuditEventType.ADMIN_ACCOUNT_UNLOCKED,
                adminActor,
                targetUser.getEmail(),
                targetUser.getRole().name(),
                null,
                ipAddress,
                userAgent,
                "SUCCESS",
                null,
                "Account manually unlocked by administrator"
        );
    }

    private long incrementAndCheckWindow(String key, int maxAttempts, int windowSeconds) {
        try {
            String redisKey = RATE_LIMIT_PREFIX + key;
            Long count = redisTemplate.opsForValue().increment(redisKey);
            if (count != null && count == 1L) {
                redisTemplate.expire(redisKey, Duration.ofSeconds(windowSeconds));
            }
            if (count != null && count > maxAttempts) {
                Long ttlSeconds = redisTemplate.getExpire(redisKey);
                return (ttlSeconds != null && ttlSeconds > 0) ? ttlSeconds : windowSeconds;
            }
            return 0L;
        } catch (DataAccessException ex) {
            if (meterRegistry != null) {
                meterRegistry.counter("redis.degraded.total", "component", "login_rate_limit", "mode", "in_memory_fallback")
                        .increment();
            }
            log.warn("Redis unavailable for auth rate limit; using in-memory sliding window fallback: {}",
                    ex.getMessage());
            return checkFallbackRateLimit(key, maxAttempts, windowSeconds);
        }
    }

    private static final int MAX_FALLBACK_BUCKETS = 10_000;

    private long checkFallbackRateLimit(String key, int maxAttempts, int windowSeconds) {
        Instant now = Instant.now();
        Instant cutoff = now.minusSeconds(windowSeconds);
        if (fallbackWindows.size() >= MAX_FALLBACK_BUCKETS) {
            fallbackWindows.entrySet().removeIf(entry -> {
                Deque<Instant> q = entry.getValue();
                synchronized (q) {
                    while (!q.isEmpty() && q.peekFirst().isBefore(cutoff)) {
                        q.pollFirst();
                    }
                    return q.isEmpty();
                }
            });
            if (fallbackWindows.size() >= MAX_FALLBACK_BUCKETS) {
                fallbackWindows.clear();
            }
        }
        Deque<Instant> timestamps = fallbackWindows.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (timestamps) {
            while (!timestamps.isEmpty() && timestamps.peekFirst().isBefore(cutoff)) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= maxAttempts) {
                Instant oldest = timestamps.peekFirst();
                return oldest != null
                        ? Math.max(1L, Duration.between(now, oldest.plusSeconds(windowSeconds)).getSeconds())
                        : windowSeconds;
            }
            timestamps.addLast(now);
            return 0L;
        }
    }

    private void logRateLimited(String action,
                                String actorEmail,
                                String ipAddress,
                                String userAgent,
                                long retryAfter,
                                String reason) {
        auditService.record(
                SecurityAuditEventType.RATE_LIMIT_EXCEEDED,
                actorEmail,
                actorEmail,
                null,
                null,
                ipAddress,
                userAgent,
                "FAILURE",
                reason,
                "Rate limit exceeded for action=" + action + " retryAfterSeconds=" + retryAfter
        );
    }

    private SecurityAuditEventType resolveAuditEventType(String rawEvent, SecurityAuditEventType fallback) {
        if (rawEvent == null || rawEvent.isBlank()) {
            return fallback;
        }
        try {
            return SecurityAuditEventType.valueOf(rawEvent);
        } catch (IllegalArgumentException ex) {
            return fallback;
        }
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
