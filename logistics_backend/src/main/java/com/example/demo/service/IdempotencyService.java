package com.example.demo.service;

import com.example.demo.entity.IdempotencyKey;
import com.example.demo.repository.IdempotencyKeyRepository;
import com.example.demo.security.TenantContext;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import io.micrometer.core.instrument.MeterRegistry;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.Locale;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Enforces request deduplication and safe replay for mutating API endpoints when callers
 * provide an Idempotency-Key header.
 */
@Slf4j
@Service
public class IdempotencyService {

    private static final String REDIS_PREFIX = "lms:idempotency:v2:";
    private static final int TTL_HOURS = 24;
    private static final int MAX_KEY_LENGTH = 128;

    private static final ThreadLocal<String> CURRENT_IDEMPOTENCY_KEY = new ThreadLocal<>();

    private final IdempotencyKeyRepository idempotencyKeyRepository;
    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper canonicalMapper;
    private final TransactionTemplate requiresNewTx;
    private MeterRegistry meterRegistry;

    @Autowired(required = false)
    public void setMeterRegistry(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    public IdempotencyService(IdempotencyKeyRepository idempotencyKeyRepository,
                              StringRedisTemplate redisTemplate,
                              ObjectMapper objectMapper,
                              PlatformTransactionManager transactionManager) {
        this.idempotencyKeyRepository = idempotencyKeyRepository;
        this.redisTemplate = redisTemplate;
        this.canonicalMapper = objectMapper.copy()
                .configure(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY, true)
                .configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true);
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public static String currentIdempotencyKey() {
        return CURRENT_IDEMPOTENCY_KEY.get();
    }

    public <T> ResponseEntity<T> executeIdempotent(String idempotencyKey,
                                                   String endpoint,
                                                   Object requestPayload,
                                                   Class<T> responseType,
                                                   Supplier<T> creator) {
        return executeIdempotent(idempotencyKey, "POST", endpoint, requestPayload, responseType, creator);
    }

    public <T> ResponseEntity<T> executeIdempotent(String idempotencyKey,
                                                   String httpMethod,
                                                   String requestPath,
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

        String normalizedMethod = httpMethod != null ? httpMethod.trim().toUpperCase(Locale.ROOT) : "POST";
        String normalizedPath = requestPath != null ? requestPath.trim() : "";
        String actor = resolveActor();
        String requestHash = sha256Hex(canonicalJson(requestPayload));

        AcquireResult<T> acquired = acquireLockOrReplay(
                trimmedKey, actor, normalizedMethod, normalizedPath, requestHash, responseType);
        if (acquired.replayResponse() != null) {
            return acquired.replayResponse();
        }

        Long recordId = acquired.recordId();
        CURRENT_IDEMPOTENCY_KEY.set(trimmedKey);
        try {
            T result = creator.get();
            String responseJson = result != null ? serializeResponse(result) : "";
            completeLock(recordId, actor, normalizedMethod, normalizedPath, trimmedKey,
                    requestHash, HttpStatus.OK.value(), responseJson);
            return ResponseEntity.ok(result);
        } catch (RuntimeException | Error ex) {
            abortInProgressLock(recordId);
            throw ex;
        } finally {
            CURRENT_IDEMPOTENCY_KEY.remove();
        }
    }

    public ResponseEntity<Void> executeVoidIdempotent(String idempotencyKey,
                                                      String httpMethod,
                                                      String requestPath,
                                                      Object requestPayload,
                                                      Runnable action) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            action.run();
            return ResponseEntity.noContent().build();
        }

        String trimmedKey = idempotencyKey.trim();
        if (trimmedKey.length() > MAX_KEY_LENGTH) {
            throw new IllegalArgumentException("Idempotency-Key exceeds maximum length of " + MAX_KEY_LENGTH);
        }

        String normalizedMethod = httpMethod != null ? httpMethod.trim().toUpperCase(Locale.ROOT) : "DELETE";
        String normalizedPath = requestPath != null ? requestPath.trim() : "";
        String actor = resolveActor();
        String requestHash = sha256Hex(canonicalJson(requestPayload));

        AcquireResult<Void> acquired = acquireLockOrReplay(
                trimmedKey, actor, normalizedMethod, normalizedPath, requestHash, Void.class);
        if (acquired.replayResponse() != null) {
            return acquired.replayResponse();
        }

        Long recordId = acquired.recordId();
        CURRENT_IDEMPOTENCY_KEY.set(trimmedKey);
        try {
            action.run();
            completeLock(recordId, actor, normalizedMethod, normalizedPath, trimmedKey,
                    requestHash, HttpStatus.NO_CONTENT.value(), "");
            return ResponseEntity.noContent().build();
        } catch (RuntimeException | Error ex) {
            abortInProgressLock(recordId);
            throw ex;
        } finally {
            CURRENT_IDEMPOTENCY_KEY.remove();
        }
    }

    @Scheduled(fixedDelay = 3600000L)
    @Transactional
    public void purgeExpiredRecords() {
        long deleted = idempotencyKeyRepository.deleteByExpiresAtBefore(Instant.now());
        if (deleted > 0) {
            log.info("Purged {} expired idempotency record(s)", deleted);
        }
    }

    private <T> AcquireResult<T> acquireLockOrReplay(String key,
                                                     String actor,
                                                     String method,
                                                     String path,
                                                     String requestHash,
                                                     Class<T> responseType) {
        String orgId = TenantContext.resolveCurrentOrganizationId();
        ResponseEntity<T> redisReplay = checkRedisReplay(actor, method, path, key, requestHash, responseType);
        if (redisReplay != null) {
            return new AcquireResult<>(null, redisReplay);
        }

        try {
            return requiresNewTx.execute(status -> {
                IdempotencyKey existing = idempotencyKeyRepository
                        .findByOrganizationIdAndIdempotencyKeyAndActorEmailAndHttpMethodAndRequestPath(
                                orgId, key, actor, method, path)
                        .orElse(null);

                if (existing != null) {
                    if (existing.getExpiresAt() != null && existing.getExpiresAt().isAfter(Instant.now())) {
                        return handleExistingRecord(existing, requestHash, responseType);
                    }
                    idempotencyKeyRepository.delete(existing);
                    idempotencyKeyRepository.flush();
                }

                IdempotencyKey lock = new IdempotencyKey();
                lock.setOrganizationId(orgId);
                lock.setIdempotencyKey(key);
                lock.setActorEmail(actor);
                lock.setHttpMethod(method);
                lock.setRequestPath(path);
                lock.setRequestHash(requestHash);
                lock.setStatus(IdempotencyKey.Status.IN_PROGRESS);
                Instant now = Instant.now();
                lock.setCreatedAt(now);
                lock.setExpiresAt(now.plus(TTL_HOURS, ChronoUnit.HOURS));
                IdempotencyKey saved = idempotencyKeyRepository.saveAndFlush(lock);
                return new AcquireResult<>(saved.getId(), null);
            });
        } catch (DataIntegrityViolationException race) {
            return requiresNewTx.execute(status -> {
                IdempotencyKey winner = idempotencyKeyRepository
                        .findByOrganizationIdAndIdempotencyKeyAndActorEmailAndHttpMethodAndRequestPath(
                                orgId, key, actor, method, path)
                        .orElse(null);
                if (winner == null) {
                    throw new IdempotencyInFlightException(
                            "Duplicate request with same Idempotency-Key is currently executing");
                }
                return handleExistingRecord(winner, requestHash, responseType);
            });
        }
    }

    private <T> AcquireResult<T> handleExistingRecord(IdempotencyKey existing,
                                                      String requestHash,
                                                      Class<T> responseType) {
        if (existing.getStatus() == IdempotencyKey.Status.IN_PROGRESS) {
            throw new IdempotencyInFlightException(
                    "Request with this Idempotency-Key is already in progress. Retry shortly.");
        }
        if (!requestHash.equals(existing.getRequestHash())) {
            throw new IdempotencyConflictException(
                    "Idempotency-Key was already used with a different request payload");
        }
        return new AcquireResult<>(null, buildReplayResponse(existing, responseType));
    }

    private void completeLock(Long recordId,
                              String actor,
                              String method,
                              String path,
                              String key,
                              String requestHash,
                              int status,
                              String responseJson) {
        if (recordId == null) {
            return;
        }
        IdempotencyKey completed = requiresNewTx.execute(txStatus -> {
            IdempotencyKey record = idempotencyKeyRepository.findById(recordId).orElse(null);
            if (record == null) {
                record = new IdempotencyKey();
                record.setOrganizationId(TenantContext.resolveCurrentOrganizationId());
                record.setIdempotencyKey(key);
                record.setActorEmail(actor);
                record.setHttpMethod(method);
                record.setRequestPath(path);
                record.setRequestHash(requestHash);
                Instant now = Instant.now();
                record.setCreatedAt(now);
                record.setExpiresAt(now.plus(TTL_HOURS, ChronoUnit.HOURS));
            }
            record.setStatus(IdempotencyKey.Status.COMPLETED);
            record.setResponseStatus(status);
            record.setResponseBody(responseJson);
            return idempotencyKeyRepository.saveAndFlush(record);
        });
        if (completed != null) {
            cacheInRedis(actor, method, path, key, completed);
        }
    }

    private void abortInProgressLock(Long recordId) {
        if (recordId == null) {
            return;
        }
        try {
            requiresNewTx.executeWithoutResult(txStatus ->
                    idempotencyKeyRepository.findById(recordId).ifPresent(record -> {
                        if (record.getStatus() == IdempotencyKey.Status.IN_PROGRESS) {
                            idempotencyKeyRepository.delete(record);
                            idempotencyKeyRepository.flush();
                        }
                    }));
        } catch (Exception cleanupEx) {
            log.warn("Failed cleaning up aborted idempotency record {}: {}", recordId, cleanupEx.getMessage());
        }
    }

    private <T> ResponseEntity<T> checkRedisReplay(String actor,
                                                   String method,
                                                   String path,
                                                   String key,
                                                   String requestHash,
                                                   Class<T> responseType) {
        IdempotencyKey cached = loadFromRedis(actor, method, path, key);
        if (cached == null || cached.getStatus() != IdempotencyKey.Status.COMPLETED) {
            return null;
        }
        if (cached.getExpiresAt() == null || !cached.getExpiresAt().isAfter(Instant.now())) {
            return null;
        }
        if (!requestHash.equals(cached.getRequestHash())) {
            throw new IdempotencyConflictException(
                    "Idempotency-Key was already used with a different request payload");
        }
        return buildReplayResponse(cached, responseType);
    }

    private <T> ResponseEntity<T> buildReplayResponse(IdempotencyKey record, Class<T> responseType) {
        int statusCode = record.getResponseStatus() != null ? record.getResponseStatus() : HttpStatus.OK.value();
        T body = null;
        if (responseType != Void.class && record.getResponseBody() != null && !record.getResponseBody().isBlank()) {
            body = deserializeResponse(record.getResponseBody(), responseType);
        }
        return ResponseEntity.status(statusCode)
                .header("X-Idempotent-Replay", "true")
                .header("X-Idempotent-Replayed", "true")
                .body(body);
    }

    private void cacheInRedis(String actor, String method, String path, String key, IdempotencyKey record) {
        try {
            String redisKey = buildRedisKey(actor, method, path, key);
            String payload = canonicalMapper.writeValueAsString(record);
            redisTemplate.opsForValue().set(redisKey, payload, Duration.ofHours(TTL_HOURS));
        } catch (DataAccessException | JsonProcessingException ex) {
            if (meterRegistry != null) {
                meterRegistry.counter("redis.degraded.total", "component", "idempotency_cache", "mode", "db_fallback")
                        .increment();
            }
            log.debug("Redis idempotency cache skipped: {}", ex.getMessage());
        }
    }

    private IdempotencyKey loadFromRedis(String actor, String method, String path, String key) {
        try {
            String json = redisTemplate.opsForValue().get(buildRedisKey(actor, method, path, key));
            if (json == null || json.isBlank()) {
                return null;
            }
            return canonicalMapper.readValue(json, IdempotencyKey.class);
        } catch (DataAccessException | JsonProcessingException ex) {
            if (meterRegistry != null) {
                meterRegistry.counter("redis.degraded.total", "component", "idempotency_cache", "mode", "db_fallback")
                        .increment();
            }
            return null;
        }
    }

    private String buildRedisKey(String actor, String method, String path, String key) {
        String orgId = TenantContext.resolveCurrentOrganizationId();
        return REDIS_PREFIX + sha256Hex(orgId + "|" + actor + "|" + method + "|" + path + "|" + key);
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
            return payload == null ? "null" : canonicalMapper.writeValueAsString(payload);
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

    private record AcquireResult<T>(Long recordId, ResponseEntity<T> replayResponse) {
    }

    public static class IdempotencyConflictException extends RuntimeException {
        public IdempotencyConflictException(String message) {
            super(message);
        }
    }

    public static class IdempotencyInFlightException extends RuntimeException {
        public IdempotencyInFlightException(String message) {
            super(message);
        }
    }
}
