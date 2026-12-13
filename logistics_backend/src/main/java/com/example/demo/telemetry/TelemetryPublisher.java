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

    private static final String STREAM_KEY = "logistics:telemetry";

    private final StringRedisTemplate redisTemplate;
    private MeterRegistry meterRegistry;

    @Autowired(required = false)
    public void setMeterRegistry(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    public void publish(String type, String description, String entityId) {
        Map<String, String> record = Map.of(
                "type", type,
                "description", description,
                "entityId", entityId != null ? entityId : "",
                "organizationId", TenantContext.resolveCurrentOrganizationId(),
                "timestamp", Instant.now().toString()
        );
        try {
            redisTemplate.opsForStream().add(STREAM_KEY, record);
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
