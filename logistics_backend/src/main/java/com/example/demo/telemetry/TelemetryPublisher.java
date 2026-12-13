package com.example.demo.telemetry;

import com.example.demo.security.TenantContext;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class TelemetryPublisher {

    public static final String STREAM_KEY_PREFIX = "logistics:telemetry:";
    public static final String ORG_REGISTRY_KEY = "logistics:telemetry:orgs";

    private final StringRedisTemplate redisTemplate;
    private MeterRegistry meterRegistry;

    @Autowired(required = false)
    public void setMeterRegistry(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    public static String streamKeyForOrganization(String organizationId) {
        return STREAM_KEY_PREFIX + TenantContext.normalizeOrganizationId(organizationId);
    }

    public void publish(String type, String description, String entityId) {
        String orgId = TenantContext.resolveCurrentOrganizationId();
        Map<String, String> record = Map.of(
                "type", type,
                "description", description,
                "entityId", entityId != null ? entityId : "",
                "organizationId", orgId,
                "timestamp", Instant.now().toString()
        );
        try {
            redisTemplate.opsForSet().add(ORG_REGISTRY_KEY, orgId);
            redisTemplate.opsForStream().add(streamKeyForOrganization(orgId), record);
        } catch (Exception e) {
            if (meterRegistry != null) {
                meterRegistry.counter("redis.degraded.total", "component", "telemetry_stream", "mode", "db_only")
                        .increment();
            }
            // Redis unavailable in some environments; telemetry is still persisted to DB
            log.warn("Redis stream publish skipped: {}", e.getMessage());
        }
    }
}
