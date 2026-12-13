package com.example.demo.telemetry;

import com.example.demo.security.TenantContext;
import com.example.demo.websocket.RedisWebSocketBridge;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import jakarta.annotation.PostConstruct;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.connection.stream.Consumer;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.ReadOffset;
import org.springframework.data.redis.connection.stream.StreamOffset;
import org.springframework.data.redis.connection.stream.StreamReadOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class TelemetryConsumer {

    private static final String STREAM_KEY = "logistics:telemetry";
    private static final String CONSUMER_GROUP = "logistics-webui";

    private final StringRedisTemplate redisTemplate;
    private final RedisWebSocketBridge webSocketBridge;
    private final ObservationRegistry observationRegistry;
    private final String consumerName = "node-" + UUID.randomUUID().toString().substring(0, 8);

    public TelemetryConsumer(StringRedisTemplate redisTemplate,
                             RedisWebSocketBridge webSocketBridge,
                             ObjectProvider<ObservationRegistry> observationRegistryProvider) {
        this.redisTemplate = redisTemplate;
        this.webSocketBridge = webSocketBridge;
        this.observationRegistry = observationRegistryProvider != null
                ? observationRegistryProvider.getIfAvailable(() -> ObservationRegistry.NOOP)
                : ObservationRegistry.NOOP;
    }

    @PostConstruct
    public void init() {
        try {
            redisTemplate.opsForStream().createGroup(STREAM_KEY, CONSUMER_GROUP);
        } catch (Exception e) {
            log.debug("Consumer group may already exist: {}", e.getMessage());
        }
    }

    @Async
    @Scheduled(fixedDelayString = "${logistics.telemetry.poll.delay.ms:2000}")
    public void consumeOnce() {
        try {
            List<MapRecord<String, Object, Object>> records = redisTemplate.opsForStream()
                    .read(Consumer.from(CONSUMER_GROUP, consumerName),
                            StreamReadOptions.empty().count(10)
                                    .block(Duration.ofMillis(500)),
                            StreamOffset.create(STREAM_KEY, ReadOffset.lastConsumed()));
            if (records == null || records.isEmpty()) {
                return;
            }
            for (MapRecord<String, Object, Object> record : records) {
                Observation.createNotStarted("redis.telemetry.consume", observationRegistry)
                        .observe(() -> {
                            Map<Object, Object> raw = record.getValue();
                            Map<String, String> value = new HashMap<>();
                            raw.forEach((k, v) -> value.put(String.valueOf(k), String.valueOf(v)));
                            String orgId = TenantContext.normalizeOrganizationId(
                                    value.getOrDefault("organizationId", TenantContext.DEFAULT_ORGANIZATION_ID));
                            webSocketBridge.broadcastToOrganization(orgId, "/topic/org/" + orgId + "/telemetry", Map.of(
                                    "type", value.getOrDefault("type", ""),
                                    "description", value.getOrDefault("description", ""),
                                    "entityId", value.getOrDefault("entityId", ""),
                                    "organizationId", orgId,
                                    "timestamp", value.getOrDefault("timestamp", "")
                            ));
                            redisTemplate.opsForStream().acknowledge(STREAM_KEY, CONSUMER_GROUP, record.getId());
                        });
            }
        } catch (Exception e) {
            log.debug("Telemetry poll skipped: {}", e.getMessage());
        }
    }
}
