package com.example.demo.service;

import com.example.demo.entity.IdempotencyKey;
import com.example.demo.repository.IdempotencyKeyRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Guarantees exactly-once creation semantics for POST /api/orders and POST /api/shipments
 * when callers supply an Idempotency-Key HTTP header.
 */
@Slf4j
@Service
public class IdempotencyService {

    private static final String REDIS_PREFIX = "lms:idempotency:";
    private static final int TTL_HOURS = 24;
    private static final int MAX_KEY_LENGTH = 128;

    private final IdempotencyKeyRepository idempotencyKeyRepository;
    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper canonicalMapper;

    public IdempotencyService(IdempotencyKeyRepository idempotencyKeyRepository,
                              StringRedisTemplate redisTemplate,
                              ObjectMapper objectMapper) {
        this.idempotencyKeyRepository = idempotencyKeyRepository;
        this.redisTemplate = redisTemplate;
        this.canonicalMapper = objectMapper.copy()
                .configure(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY, true)
                .configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true);
    }

    @Transactional
    public <T> ResponseEntity<T> executeIdempotent(String idempotencyKey,
                                                   String endpoint,
                                                   Object requestPayload,
                                                   Class<T> responseType,
                                                   Supplier<T> creator) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return ResponseEntity.ok(creator.get());
        }

        String trimmedKey = idempotencyKey.trim();
        if (trimmedKey.length() > MAX_KEY_LENGTH) {
            throw new IllegalArgumentException("Idempotency-Key exceeds maximum length of " + MAX_KEY_LENGTH);
        }

        String actor = resolveActor();
        String requestHash = sha256Hex(canonicalJson(requestPayload));

        ResponseEntity<T> cachedReplay = checkExistingReplay(actor, endpoint, trimmedKey, requestHash, responseType);
        if (cachedReplay != null) {
            return cachedReplay;
        }

        T created = creator.get();
        String responseJson = serializeResponse(created);

        IdempotencyKey record = new IdempotencyKey();
        record.setIdempotencyKey(trimmedKey);
        record.setActorEmail(actor);
        record.setEndpoint(endpoint);
        record.setRequestHash(requestHash);
        record.setResponseStatus(HttpStatus.OK.value());
        record.setResponseBody(responseJson);
        Instant now = Instant.now();
        record.setCreatedAt(now);
        record.setExpiresAt(now.plus(TTL_HOURS, ChronoUnit.HOURS));

        try {
            idempotencyKeyRepository.saveAndFlush(record);
            cacheInRedis(actor, endpoint, trimmedKey, record);
        } catch (DataIntegrityViolationException ex) {
            ResponseEntity<T> concurrentReplay = checkExistingReplay(actor, endpoint, trimmedKey, requestHash, responseType);
            if (concurrentReplay != null) {
                return concurrentReplay;
            }
            throw ex;
        }

        return ResponseEntity.ok(created);
    }

    private <T> ResponseEntity<T> checkExistingReplay(String actor,
                                                      String endpoint,
                                                      String key,
                                                      String requestHash,
                                                      Class<T> responseType) {
        IdempotencyKey cached = loadFromRedis(actor, endpoint, key);
        if (cached == null) {
            cached = idempotencyKeyRepository
                    .findByActorEmailAndEndpointAndIdempotencyKey(actor, endpoint, key)
                    .orElse(null);
        }

        if (cached == null) {
            return null;
        }

        if (cached.getExpiresAt() == null || !cached.getExpiresAt().isAfter(Instant.now())) {
            if (cached.getId() != null) {
                idempotencyKeyRepository.delete(cached);
                idempotencyKeyRepository.flush();
            }
            return null;
        }

        if (!requestHash.equals(cached.getRequestHash())) {
            throw new IdempotencyConflictException(
                    "Idempotency-Key was already used with a different request payload");
        }

        T body = deserializeResponse(cached.getResponseBody(), responseType);
        return ResponseEntity.status(cached.getResponseStatus())
                .header("X-Idempotent-Replayed", "true")
                .body(body);
    }

    private void cacheInRedis(String actor, String endpoint, String key, IdempotencyKey record) {
        try {
            String redisKey = buildRedisKey(actor, endpoint, key);
            String payload = canonicalMapper.writeValueAsString(record);
            redisTemplate.opsForValue().set(redisKey, payload, Duration.ofHours(TTL_HOURS));
        } catch (DataAccessException | JsonProcessingException ex) {
            log.debug("Redis idempotency cache skipped: {}", ex.getMessage());
        }
    }

    private IdempotencyKey loadFromRedis(String actor, String endpoint, String key) {
        try {
            String json = redisTemplate.opsForValue().get(buildRedisKey(actor, endpoint, key));
            if (json == null || json.isBlank()) {
                return null;
            }
            return canonicalMapper.readValue(json, IdempotencyKey.class);
        } catch (DataAccessException | JsonProcessingException ex) {
            return null;
        }
    }

    private String buildRedisKey(String actor, String endpoint, String key) {
        return REDIS_PREFIX + sha256Hex(actor + "|" + endpoint + "|" + key);
    }

    private String resolveActor() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated()
                && !(auth instanceof AnonymousAuthenticationToken)
                && auth.getName() != null && !auth.getName().isBlank()) {
            return auth.getName();
        }
        return "SYSTEM";
    }

    private String canonicalJson(Object payload) {
        try {
            return canonicalMapper.writeValueAsString(payload);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to canonicalize idempotent request", ex);
        }
    }

    private String serializeResponse(Object response) {
        try {
            return canonicalMapper.writeValueAsString(response);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize idempotent response", ex);
        }
    }

    private <T> T deserializeResponse(String json, Class<T> responseType) {
        try {
            return canonicalMapper.readValue(json, responseType);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to deserialize cached idempotent response", ex);
        }
    }

    private static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
        }
    }

    public static class IdempotencyConflictException extends RuntimeException {
        public IdempotencyConflictException(String message) {
            super(message);
        }
    }
}
