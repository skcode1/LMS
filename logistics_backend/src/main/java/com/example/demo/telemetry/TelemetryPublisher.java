package com.example.demo.telemetry;

import java.time.Instant;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class TelemetryPublisher {

    private static final String STREAM_KEY = "logistics:telemetry";

    private final StringRedisTemplate redisTemplate;

    public void publish(String type, String description, String entityId) {
        Map<String, String> record = Map.of(
                "type", type,
                "description", description,
                "entityId", entityId != null ? entityId : "",
                "timestamp", Instant.now().toString()
        );
        try {
            redisTemplate.opsForStream().add(STREAM_KEY, record);
        } catch (Exception e) {
            // Redis unavailable in some environments; telemetry is still persisted to DB
            log.warn("Redis stream publish skipped: {}", e.getMessage());
        }
    }
}
