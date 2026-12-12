package com.example.demo.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.oauth2.client.web.AuthorizationRequestRepository;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.stereotype.Component;
import org.springframework.util.SerializationUtils;

/**
 * Redis-backed OAuth2 AuthorizationRequest repository using Spring SerializationUtils
 * encoded as Base64 strings, with an automatic in-memory fallback when Redis is unavailable.
 */
@Slf4j
@Component
public class RedisOAuth2AuthorizationRequestRepository
        implements AuthorizationRequestRepository<OAuth2AuthorizationRequest> {

    private static final String PREFIX = "rl:oauth:authreq:";
    private static final Duration TTL = Duration.ofMinutes(10);

    private final StringRedisTemplate redisTemplate;
    private final ConcurrentMap<String, CachedRequest> fallbackStore = new ConcurrentHashMap<>();

    public RedisOAuth2AuthorizationRequestRepository(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    @Override
    public OAuth2AuthorizationRequest loadAuthorizationRequest(HttpServletRequest request) {
        String state = resolveState(request);
        if (state == null) {
            return null;
        }
        try {
            String raw = redisTemplate.opsForValue().get(key(state));
            if (raw != null && !raw.isBlank()) {
                return deserialize(raw);
            }
        } catch (DataAccessException ex) {
            log.warn("Redis unavailable loading OAuth2 authorization request; checking in-memory store: {}",
                    ex.getMessage());
        }
        CachedRequest cached = fallbackStore.get(state);
        if (cached != null && cached.expiresAt().isAfter(Instant.now())) {
            return cached.request();
        }
        return null;
    }

    @Override
    public void saveAuthorizationRequest(OAuth2AuthorizationRequest authorizationRequest,
                                         HttpServletRequest request,
                                         HttpServletResponse response) {
        if (authorizationRequest == null) {
            removeAuthorizationRequest(request, response);
            return;
        }
        String state = authorizationRequest.getState();
        if (state == null || state.isBlank()) {
            throw new IllegalArgumentException("OAuth2AuthorizationRequest state must not be blank");
        }
        String serialized = serialize(authorizationRequest);
        try {
            redisTemplate.opsForValue().set(key(state), serialized, TTL);
        } catch (DataAccessException ex) {
            log.warn("Redis unavailable saving OAuth2 authorization request; using in-memory fallback: {}",
                    ex.getMessage());
            pruneExpiredFallback();
            fallbackStore.put(state, new CachedRequest(authorizationRequest, Instant.now().plus(TTL)));
        }
    }

    @Override
    public OAuth2AuthorizationRequest removeAuthorizationRequest(HttpServletRequest request,
                                                                   HttpServletResponse response) {
        String state = resolveState(request);
        if (state == null) {
            return null;
        }
        try {
            String raw = redisTemplate.opsForValue().getAndDelete(key(state));
            if (raw != null && !raw.isBlank()) {
                return deserialize(raw);
            }
        } catch (DataAccessException ex) {
            log.warn("Redis unavailable removing OAuth2 authorization request; checking in-memory fallback: {}",
                    ex.getMessage());
        }
        CachedRequest removed = fallbackStore.remove(state);
        if (removed != null && removed.expiresAt().isAfter(Instant.now())) {
            return removed.request();
        }
        return null;
    }

    private String key(String state) {
        return PREFIX + state;
    }

    private String resolveState(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        String state = request.getParameter("state");
        return (state != null && !state.isBlank()) ? state.trim() : null;
    }

    private String serialize(OAuth2AuthorizationRequest request) {
        byte[] bytes = SerializationUtils.serialize(request);
        if (bytes == null) {
            throw new IllegalStateException("Failed to serialize OAuth2AuthorizationRequest");
        }
        return Base64.getEncoder().encodeToString(bytes);
    }

    private OAuth2AuthorizationRequest deserialize(String encoded) {
        try {
            byte[] bytes = Base64.getDecoder().decode(encoded);
            Object obj = SerializationUtils.deserialize(bytes);
            if (obj instanceof OAuth2AuthorizationRequest authReq) {
                return authReq;
            }
            return null;
        } catch (RuntimeException ex) {
            log.warn("Failed to deserialize OAuth2AuthorizationRequest from store: {}", ex.getMessage());
            return null;
        }
    }

    private void pruneExpiredFallback() {
        if (fallbackStore.size() < 1000) {
            return;
        }
        Instant now = Instant.now();
        for (Map.Entry<String, CachedRequest> entry : fallbackStore.entrySet()) {
            if (!entry.getValue().expiresAt().isAfter(now)) {
                fallbackStore.remove(entry.getKey());
            }
        }
    }

    private record CachedRequest(OAuth2AuthorizationRequest request, Instant expiresAt) {
    }
}
