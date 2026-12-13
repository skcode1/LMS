package com.example.demo.telemetry;

import com.example.demo.security.TenantContext;
import com.example.demo.websocket.RedisWebSocketBridge;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import jakarta.annotation.PostConstruct;
import java.time.Duration;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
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

    private static final String CONSUMER_GROUP = "logistics-webui";

    private final StringRedisTemplate redisTemplate;
    private final RedisWebSocketBridge webSocketBridge;
    private final ObservationRegistry observationRegistry;
    private final String consumerName = "node-" + UUID.randomUUID().toString().substring(0, 8);
    private final Set<String> initializedStreams = ConcurrentHashMap.newKeySet();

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
        ensureGroupForStream(TelemetryPublisher.streamKeyForOrganization(TenantContext.DEFAULT_ORGANIZATION_ID));
    }

    @Async
    @Scheduled(fixedDelayString = "${logistics.telemetry.poll.delay.ms:2000}")
    public void consumeOnce() {
        for (String orgId : resolveTrackedOrganizations()) {
            consumeOrgStream(orgId);
        }
    }

    private Set<String> resolveTrackedOrganizations() {
        Set<String> orgs = new LinkedHashSet<>();
        orgs.add(TenantContext.DEFAULT_ORGANIZATION_ID);
        try {
            Set<String> registered = redisTemplate.opsForSet().members(TelemetryPublisher.ORG_REGISTRY_KEY);
            if (registered != null) {
                for (String org : registered) {
                    orgs.add(TenantContext.normalizeOrganizationId(org));
                }
            }
        } catch (Exception e) {
            log.debug("Unable to list registered telemetry org streams: {}", e.getMessage());
        }
        return orgs;
    }

    private void ensureGroupForStream(String streamKey) {
        if (!initializedStreams.add(streamKey)) {
            return;
        }
        try {
            redisTemplate.opsForStream().createGroup(streamKey, CONSUMER_GROUP);
        } catch (Exception e) {
            log.debug("Consumer group check for {}: {}", streamKey, e.getMessage());
        }
    }

    private void consumeOrgStream(String orgId) {
        String normalizedOrg = TenantContext.normalizeOrganizationId(orgId);
        String streamKey = TelemetryPublisher.streamKeyForOrganization(normalizedOrg);
        ensureGroupForStream(streamKey);
        try {
            List<MapRecord<String, Object, Object>> records = redisTemplate.opsForStream()
                    .read(Consumer.from(CONSUMER_GROUP, consumerName),
                            StreamReadOptions.empty().count(10)
                                    .block(Duration.ofMillis(200)),
                            StreamOffset.create(streamKey, ReadOffset.lastConsumed()));
            if (records == null || records.isEmpty()) {
                return;
            }
            for (MapRecord<String, Object, Object> record : records) {
                Observation.createNotStarted("redis.telemetry.consume", observationRegistry)
                        .observe(() -> {
                            Map<Object, Object> raw = record.getValue();
                            Map<String, String> value = new HashMap<>();
                            raw.forEach((k, v) -> value.put(String.valueOf(k), String.valueOf(v)));
                            String recordOrg = TenantContext.normalizeOrganizationId(
                                    value.getOrDefault("organizationId", normalizedOrg));
                            webSocketBridge.broadcastToOrganization(
                                    recordOrg,
                                    "/topic/org/" + recordOrg + "/telemetry",
                                    Map.of(
                                            "type", value.getOrDefault("type", ""),
                                            "description", value.getOrDefault("description", ""),
                                            "entityId", value.getOrDefault("entityId", ""),
                                            "organizationId", recordOrg,
                                            "timestamp", value.getOrDefault("timestamp", "")
                                    ));
                            redisTemplate.opsForStream().acknowledge(streamKey, CONSUMER_GROUP, record.getId());
                        });
            }
        } catch (Exception e) {
            log.debug("Telemetry poll skipped for stream={}: {}", streamKey, e.getMessage());
        }
    }
}
