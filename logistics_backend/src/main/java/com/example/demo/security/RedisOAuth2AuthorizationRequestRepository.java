package com.example.demo.security;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.oauth2.client.web.AuthorizationRequestRepository;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.stereotype.Component;

/**
 * Redis-backed OAuth2 AuthorizationRequest repository using strict JSON DTO serialization
 * (avoiding unsafe Java native deserialization) with a bounded in-memory fallback.
 */
@Slf4j
@Component
public class RedisOAuth2AuthorizationRequestRepository
        implements AuthorizationRequestRepository<OAuth2AuthorizationRequest> {

    private static final String PREFIX = "rl:oauth:authreq:";
    private static final Duration TTL = Duration.ofMinutes(10);
    private static final int MAX_FALLBACK_ENTRIES = 10_000;

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final ConcurrentMap<String, CachedRequest> fallbackStore = new ConcurrentHashMap<>();

    public RedisOAuth2AuthorizationRequestRepository(StringRedisTemplate redisTemplate) {
        this(redisTemplate, new ObjectMapper());
    }

    @Autowired
    public RedisOAuth2AuthorizationRequestRepository(StringRedisTemplate redisTemplate,
                                                     ObjectMapper objectMapper) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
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
        SerializedAuthorizationRequest dto = new SerializedAuthorizationRequest(
                request.getAuthorizationUri(),
                request.getClientId(),
                request.getRedirectUri(),
                request.getScopes() != null ? List.copyOf(request.getScopes()) : List.of(),
                request.getState(),
                sanitizeStringMap(request.getAdditionalParameters()),
                sanitizeStringMap(request.getAttributes()),
                request.getAuthorizationRequestUri()
        );
        try {
            return objectMapper.writeValueAsString(dto);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize OAuth2AuthorizationRequest", ex);
        }
    }

    private OAuth2AuthorizationRequest deserialize(String json) {
        try {
            SerializedAuthorizationRequest dto = objectMapper.readValue(json, SerializedAuthorizationRequest.class);
            if (dto == null || dto.authorizationUri() == null || dto.clientId() == null) {
                return null;
            }
            Set<String> scopes = dto.scopes() != null ? new LinkedHashSet<>(dto.scopes()) : Set.of();
            Map<String, Object> additionalParams = dto.additionalParameters() != null
                    ? new LinkedHashMap<>(dto.additionalParameters()) : Map.of();
            Map<String, Object> attributes = dto.attributes() != null
                    ? new LinkedHashMap<>(dto.attributes()) : Map.of();

            OAuth2AuthorizationRequest.Builder builder = OAuth2AuthorizationRequest.authorizationCode()
                    .authorizationUri(dto.authorizationUri())
                    .clientId(dto.clientId())
                    .redirectUri(dto.redirectUri())
                    .scopes(scopes)
                    .state(dto.state())
                    .additionalParameters(additionalParams)
                    .attributes(attributes);
            if (dto.authorizationRequestUri() != null && !dto.authorizationRequestUri().isBlank()) {
                builder.authorizationRequestUri(dto.authorizationRequestUri());
            }
            return builder.build();
        } catch (JsonProcessingException | RuntimeException ex) {
            log.warn("Failed to deserialize OAuth2AuthorizationRequest JSON from store: {}", ex.getMessage());
            return null;
        }
    }

    private Map<String, String> sanitizeStringMap(Map<String, Object> source) {
        Map<String, String> result = new LinkedHashMap<>();
        if (source == null) {
            return result;
        }
        for (Map.Entry<String, Object> entry : source.entrySet()) {
            if (entry.getKey() != null && entry.getValue() != null) {
                result.put(entry.getKey(), String.valueOf(entry.getValue()));
            }
        }
        return result;
    }

    private void pruneExpiredFallback() {
        if (fallbackStore.size() < MAX_FALLBACK_ENTRIES) {
            return;
        }
        Instant now = Instant.now();
        for (Map.Entry<String, CachedRequest> entry : fallbackStore.entrySet()) {
            if (!entry.getValue().expiresAt().isAfter(now)) {
                fallbackStore.remove(entry.getKey());
            }
        }
        if (fallbackStore.size() >= MAX_FALLBACK_ENTRIES) {
            fallbackStore.clear();
        }
    }

    private record SerializedAuthorizationRequest(
            String authorizationUri,
            String clientId,
            String redirectUri,
            List<String> scopes,
            String state,
            Map<String, String> additionalParameters,
            Map<String, String> attributes,
            String authorizationRequestUri
    ) {
    }

    private record CachedRequest(OAuth2AuthorizationRequest request, Instant expiresAt) {
    }
}
