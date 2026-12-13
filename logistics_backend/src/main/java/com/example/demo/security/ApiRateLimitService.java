package com.example.demo.security;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * Distributed Redis-backed sliding-window API rate limiter with an automatic
 * thread-safe in-memory fallback when Redis is unavailable.
 */
@Slf4j
@Service
public class ApiRateLimitService {

    private static final String REDIS_PREFIX = "lms:api:rl:";
    private static final int WINDOW_SECONDS = 60;
    private static final int MAX_FALLBACK_BUCKETS = 10_000;

    private final ApiRateLimitProperties properties;
    private final StringRedisTemplate redisTemplate;
    private final ConcurrentMap<String, Deque<Instant>> fallbackWindows = new ConcurrentHashMap<>();
    private MeterRegistry meterRegistry;

    public ApiRateLimitService(ApiRateLimitProperties properties, StringRedisTemplate redisTemplate) {
        this.properties = properties;
        this.redisTemplate = redisTemplate;
    }

    @Autowired(required = false)
    public void setMeterRegistry(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    public boolean isEnabled() {
        return properties.isEnabled();
    }

    public RateLimitResult check(String tier, String subjectKey, int limitPerMinute) {
        int effectiveLimit = Math.max(1, limitPerMinute);
        long epochMinute = Instant.now().getEpochSecond() / WINDOW_SECONDS;
        long secondsIntoMinute = Instant.now().getEpochSecond() % WINDOW_SECONDS;
        long resetSeconds = Math.max(1L, WINDOW_SECONDS - secondsIntoMinute);

        try {
            String redisKey = REDIS_PREFIX + tier + ":" + subjectKey + ":" + epochMinute;
            Long count = redisTemplate.opsForValue().increment(redisKey);
            if (count != null && count == 1L) {
                redisTemplate.expire(redisKey, Duration.ofSeconds(WINDOW_SECONDS + 5));
            }
            long current = count != null ? count : 1L;
            boolean allowed = current <= effectiveLimit;
            long remaining = Math.max(0L, effectiveLimit - current);
            return new RateLimitResult(allowed, effectiveLimit, remaining, resetSeconds);
        } catch (DataAccessException ex) {
            if (meterRegistry != null) {
                meterRegistry.counter("redis.degraded.total", "component", "api_rate_limit", "mode", "in_memory_fallback")
                        .increment();
            }
            log.debug("Redis unavailable for API rate limiter; using in-memory sliding window fallback");
        }

        return checkInMemory(tier + ":" + subjectKey, effectiveLimit);
    }

    private RateLimitResult checkInMemory(String bucketKey, int limit) {
        Instant now = Instant.now();
        Instant cutoff = now.minusSeconds(WINDOW_SECONDS);
        pruneFallbackIfNeeded(cutoff);
        Deque<Instant> timestamps = fallbackWindows.computeIfAbsent(bucketKey, k -> new ArrayDeque<>());
        synchronized (timestamps) {
            while (!timestamps.isEmpty() && timestamps.peekFirst().isBefore(cutoff)) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= limit) {
                Instant oldest = timestamps.peekFirst();
                long retryAfter = oldest != null
                        ? Math.max(1L, Duration.between(now, oldest.plusSeconds(WINDOW_SECONDS)).getSeconds())
                        : WINDOW_SECONDS;
                return new RateLimitResult(false, limit, 0L, retryAfter);
            }
            timestamps.addLast(now);
            long remaining = Math.max(0L, limit - timestamps.size());
            return new RateLimitResult(true, limit, remaining, WINDOW_SECONDS);
        }
    }

    private void pruneFallbackIfNeeded(Instant cutoff) {
        if (fallbackWindows.size() < MAX_FALLBACK_BUCKETS) {
            return;
        }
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

    public ApiRateLimitProperties getProperties() {
        return properties;
    }

    public record RateLimitResult(boolean allowed, int limit, long remaining, long retryAfterSeconds) {
    }
}
