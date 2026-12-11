package com.example.demo.security;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * Tracks revoked access JWT identifiers (jti) in Redis until expiry and fails closed by default
 * when the distributed revocation store is unreachable.
 */
@Slf4j
@Service
public class TokenRevocationService {

    private static final String REVOKED_JTI_PREFIX = "lms:auth:revoked:jti:";

    private final StringRedisTemplate redisTemplate;
    private final AppSecurityProperties securityProperties;
    private final MeterRegistry meterRegistry;
    private final ConcurrentMap<String, Instant> fallbackRevokedJtis = new ConcurrentHashMap<>();

    public TokenRevocationService(StringRedisTemplate redisTemplate) {
        this(redisTemplate, true, null);
    }

    public TokenRevocationService(StringRedisTemplate redisTemplate, boolean failClosed) {
        this(redisTemplate, failClosed, null);
    }

    @Autowired
    public TokenRevocationService(StringRedisTemplate redisTemplate,
                                  ObjectProvider<AppSecurityProperties> securityPropertiesProvider,
                                  ObjectProvider<MeterRegistry> meterRegistryProvider) {
        this(
                redisTemplate,
                securityPropertiesProvider != null && securityPropertiesProvider.getIfAvailable() != null
                        ? securityPropertiesProvider.getIfAvailable()
                        : defaultFailClosedProperties(),
                meterRegistryProvider != null ? meterRegistryProvider.getIfAvailable() : null
        );
    }

    private TokenRevocationService(StringRedisTemplate redisTemplate,
                                   boolean failClosed,
                                   MeterRegistry meterRegistry) {
        this(redisTemplate, propertiesWithFailClosed(failClosed), meterRegistry);
    }

    private TokenRevocationService(StringRedisTemplate redisTemplate,
                                   AppSecurityProperties securityProperties,
                                   MeterRegistry meterRegistry) {
        this.redisTemplate = redisTemplate;
        this.securityProperties = securityProperties;
        this.meterRegistry = meterRegistry;
    }

    public boolean isFailClosed() {
        return securityProperties == null
                || securityProperties.getRevocation() == null
                || securityProperties.getRevocation().isFailClosed();
    }

    public void revokeJti(String jti, Instant expiresAt) {
        if (jti == null || jti.isBlank()) {
            return;
        }
        Instant effectiveExpiry = expiresAt != null ? expiresAt : Instant.now().plusSeconds(900);
        Duration ttl = Duration.between(Instant.now(), effectiveExpiry);
        if (ttl.isZero() || ttl.isNegative()) {
            return;
        }

        pruneExpired();
        fallbackRevokedJtis.put(jti, effectiveExpiry);

        try {
            redisTemplate.opsForValue().set(REVOKED_JTI_PREFIX + jti, "1", ttl);
        } catch (DataAccessException ex) {
            recordDegradedMetric();
            if (isFailClosed()) {
                log.error("Redis unavailable storing revoked jti while fail-closed is enabled: {}", ex.getMessage());
                throw new RevocationStoreUnavailableException(
                        "Unable to record token revocation in distributed revocation store", ex);
            }
            log.warn("Redis unavailable storing revoked jti; recorded in fallback store (fail-open test mode): {}",
                    ex.getMessage());
        }
    }

    public boolean isRevoked(String jti) {
        if (jti == null || jti.isBlank()) {
            return false;
        }
        pruneExpired();
        Instant localExpiry = fallbackRevokedJtis.get(jti);
        if (localExpiry != null && localExpiry.isAfter(Instant.now())) {
            return true;
        }
        try {
            return Boolean.TRUE.equals(redisTemplate.hasKey(REVOKED_JTI_PREFIX + jti));
        } catch (DataAccessException ex) {
            recordDegradedMetric();
            if (isFailClosed()) {
                log.error("Redis unavailable checking token revocation; failing closed: {}", ex.getMessage());
                throw new RevocationStoreUnavailableException(
                        "Token revocation store unavailable; failing closed", ex);
            }
            log.warn("Redis unavailable checking revoked jti; using fallback result only (fail-open test mode): {}",
                    ex.getMessage());
            return false;
        }
    }

    private void recordDegradedMetric() {
        if (meterRegistry != null) {
            meterRegistry.counter(
                    "redis.degraded.total",
                    "component", "token_revocation",
                    "mode", isFailClosed() ? "fail_closed" : "fail_open"
            ).increment();
        }
    }

    private static AppSecurityProperties defaultFailClosedProperties() {
        return propertiesWithFailClosed(true);
    }

    private static AppSecurityProperties propertiesWithFailClosed(boolean failClosed) {
        AppSecurityProperties props = new AppSecurityProperties();
        props.getRevocation().setFailClosed(failClosed);
        return props;
    }

    private void pruneExpired() {
        if (fallbackRevokedJtis.size() < 2000) {
            return;
        }
        Instant now = Instant.now();
        for (Map.Entry<String, Instant> entry : fallbackRevokedJtis.entrySet()) {
            if (!entry.getValue().isAfter(now)) {
                fallbackRevokedJtis.remove(entry.getKey());
            }
        }
    }
}
